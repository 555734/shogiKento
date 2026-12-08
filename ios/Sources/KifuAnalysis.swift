import Foundation
#if canImport(CryptoKit)
import CryptoKit
#endif

/// Metadata of a copied KIF record: players, date, event, place, time control, opening, number of
/// moves and the result. Same rules as Android's KifuParser.java.
struct KifuGame: Equatable {
    static let black=1,white = -1
    enum Outcome: Int {case unknown=0,blackWin=1,whiteWin=2,draw=3,aborted=4}
    var black="",white="",event="",site="",timeControl="",opening="",dateText=""
    /// yyyyMMddHHmmss, 0 when the record has no date.
    var dateKey: Int64=0
    /// Moves actually played (terminal entries such as 投了 are not moves).
    var moves=0
    var outcome=Outcome.unknown
    var reason=""
    var service=""
    var fingerprint=""
    var winnerSide: Int {outcome == .blackWin ? 1:outcome == .whiteWin ? -1:0}
    func player(_ side:Int)->String {side==1 ? black:white}
    /// Group of the per-event table: the 棋戦 line, else the service, else 棋戦不明.
    var group: String {!event.isEmpty ? event:!service.isEmpty ? service:"棋戦不明"}
    static func sideName(_ side:Int)->String {side==1 ? "先手":"後手"}
}

enum KifuMeta {
    private static let terminals=["投了","中断","持将棋","千日手","詰み","切れ負け","時間切れ","反則勝ち","反則負け","入玉勝ち","宣言勝ち","不戦勝","不戦敗","トライ"]
    private static func regex(_ pattern:String)->NSRegularExpression {try! NSRegularExpression(pattern:pattern)}
    private static let move=regex(#"^(\d+)\s+(\S.*)$"#),time=regex(#"\s*\(\s*\d+\s*:.*$"#),spaces=regex(#"\s+"#),made=regex(#"^まで\s*(\d+)\s*手(.*)$"#)
    private static let madeSide=regex(#"(先手|後手|下手|上手|▲|△|☗|☖)の?([^。、]*?)(勝ち|勝|負け|負)"#)
    private static let date=regex(#"(\d{4})\s*[/\-年.]\s*(\d{1,2})\s*[/\-月.]\s*(\d{1,2})(?:\s*日)?(?:\s*\([^)]*\))?(?:\s*T?\s*(\d{1,2}):(\d{2})(?::(\d{2}))?)?"#)
    private static let bracketTail=regex(#"\s*[(\[【〔<][^()\[\]【】〔〕<>]*[)\]】〕>]\s*$"#)
    private static let rankTail=try! NSRegularExpression(pattern:#"\s+(\S*(段|級|位|名人|竜王|王座|棋王|王将|棋聖|叡王|女流\S*)|r?\d{2,5}(\.\d+)?|lv\.?\s*\d+|rating\S*)$"#,options:[.caseInsensitive])

    static func groups(_ re:NSRegularExpression,_ text:String,anchored:Bool=false)->[String]? {
        guard let hit=re.firstMatch(in:text,range:NSRange(text.startIndex...,in:text)) else{return nil}
        return (0..<hit.numberOfRanges).map{i in hit.range(at:i).location==NSNotFound ? "":Range(hit.range(at:i),in:text).map{String(text[$0])} ?? ""}
    }
    static func replace(_ re:NSRegularExpression,_ text:String,_ with:String="")->String {re.stringByReplacingMatches(in:text,range:NSRange(text.startIndex...,in:text),withTemplate:with)}
    static func trim(_ s:String)->String {s.trimmingCharacters(in:.whitespacesAndNewlines)}

    /// Metadata of one KIF record, or nil when the text holds no game.
    static func parse(_ text:String)->KifuGame? {
        let normalized=text.precomposedStringWithCompatibilityMapping.replacingOccurrences(of:"\r\n",with:"\n").replacingOccurrences(of:"\r",with:"\n").replacingOccurrences(of:"\u{feff}",with:"")
        var g=KifuGame(),moveKey="",header="",last=0,terminalNumber=0,madeMoves = -1,terminal:String?,madeRest:String?,endDate:String?,body=false
        for raw in normalized.components(separatedBy:"\n") {
            let line=trim(raw)
            if line.isEmpty || line.hasPrefix("*") || line.hasPrefix("#") || line.hasPrefix("&"){continue}
            if line.hasPrefix("変化"){break}
            if let m=groups(made,line){madeMoves=Int(m[1]) ?? -1;madeRest=m[2];body=true;continue}
            if let m=groups(move,line),let n=Int(m[1]) {
                body=true
                let token=replace(spaces,replace(time,m[2]))
                if let end=terminals.first(where:{token.hasPrefix($0)}){if terminal==nil{terminal=end;terminalNumber=n}}
                else if terminal==nil{last=n;moveKey+=token+","}
                continue
            }
            if !body{header+=line+"\n"}
            guard let colon=line.firstIndex(of:":"),colon != line.startIndex else{continue}
            let key=trim(String(line[..<colon])),value=trim(String(line[line.index(after:colon)...]))
            switch key {
            case "先手","下手":if g.black.isEmpty{g.black=value}
            case "後手","上手":if g.white.isEmpty{g.white=value}
            case "開始日時","対局日":if g.dateKey==0{setDate(&g,value)}
            case "終了日時":if endDate==nil{endDate=value}
            case "棋戦":if g.event.isEmpty{g.event=value}
            case "場所":if g.site.isEmpty{g.site=value}
            case "持ち時間":if g.timeControl.isEmpty{g.timeControl=value}
            case "戦型":if g.opening.isEmpty{g.opening=value}
            default:break
            }
        }
        g.moves=last>0 ? last:max(0,madeMoves)
        if g.moves==0 && g.black.isEmpty && g.white.isEmpty{return nil}
        // A terminal entry belongs to the side to move: in an even game 先手 plays the odd numbers.
        var terminalOutcome=KifuGame.Outcome.unknown,terminalReason:String?
        if let terminal {
            let s=terminalNumber%2==1 ? 1:-1
            switch terminal {
            case "投了":terminalOutcome=loss(s);terminalReason="投了"
            case "詰み":terminalOutcome=loss(s);terminalReason="詰み"
            case "切れ負け","時間切れ":terminalOutcome=loss(s);terminalReason="時間切れ"
            case "反則負け":terminalOutcome=loss(s);terminalReason="反則"
            case "反則勝ち":terminalOutcome=win(s);terminalReason="反則"
            case "入玉勝ち","宣言勝ち","トライ":terminalOutcome=win(s);terminalReason="入玉宣言"
            case "不戦勝":terminalOutcome=win(s);terminalReason="不戦"
            case "不戦敗":terminalOutcome=loss(s);terminalReason="不戦"
            case "千日手":terminalOutcome = .draw;terminalReason="千日手"
            case "持将棋":terminalOutcome = .draw;terminalReason="持将棋"
            case "中断":terminalOutcome = .aborted;terminalReason="中断"
            default:break
            }
        }
        // The summary line names the winner directly and wins over the terminal entry.
        var madeOutcome=KifuGame.Outcome.unknown,madeReason:String?
        if let r=madeRest {
            if r.contains("千日手"){madeOutcome = .draw;madeReason="千日手"}
            else if r.contains("持将棋"){madeOutcome = .draw;madeReason="持将棋"}
            else if r.contains("引き分け") || r.contains("引分"){madeOutcome = .draw;madeReason="引き分け"}
            else if r.contains("中断"){madeOutcome = .aborted;madeReason="中断"}
            else if let m=groups(madeSide,r){let s=["先手","下手","▲","☗"].contains(m[1]) ? 1:-1;madeOutcome=m[3].hasPrefix("勝") ? win(s):loss(s);madeReason=reasonWords(r)}
            else if r.contains("詰"){let n=madeMoves>0 ? madeMoves:g.moves;if n>0{madeOutcome=win(n%2==1 ? 1:-1);madeReason="詰み"}}
        }
        g.outcome=madeOutcome != .unknown ? madeOutcome:terminalOutcome
        g.reason=terminalReason ?? madeReason ?? "結果記載なし"
        if g.dateKey==0,let endDate{setDate(&g,endDate)}
        g.service=service(header)
        g.fingerprint=digest("\(baseName(g.black))|\(baseName(g.white))|\(g.dateKey)|\(moveKey)|\(g.outcome.rawValue)")
        return g
    }
    static func win(_ side:Int)->KifuGame.Outcome {side==1 ? .blackWin:.whiteWin}
    static func loss(_ side:Int)->KifuGame.Outcome {side==1 ? .whiteWin:.blackWin}
    private static func reasonWords(_ r:String)->String {
        if r.contains("切断") || r.contains("接続"){return "切断"}
        if r.contains("時間切れ") || r.contains("切れ負け") || r.contains("切れ"){return "時間切れ"}
        if r.contains("反則"){return "反則"}
        if r.contains("入玉") || r.contains("宣言"){return "入玉宣言"}
        if r.contains("詰"){return "詰み"}
        if r.contains("不戦"){return "不戦"}
        return "投了"
    }
    private static func setDate(_ g:inout KifuGame,_ value:String) {
        guard let m=groups(date,value),let y=Int64(m[1]),let mo=Int64(m[2]),let d=Int64(m[3]),(1...12).contains(mo),(1...31).contains(d) else{return}
        let h=Int64(m[4]) ?? 0,mi=Int64(m[5]) ?? 0,s=Int64(m[6]) ?? 0
        g.dateKey=dateKey([y,mo,d,h,mi,s])
        g.dateText=String(format:"%04d/%02d/%02d",Int(y),Int(mo),Int(d))+(m[4].isEmpty ? "":String(format:" %02d:%02d",Int(h),Int(mi)))
    }
    /// yyyyMMddHHmmss from year, month, day, hour, minute, second.
    static func dateKey(_ parts:[Int64])->Int64 {parts.reduce(Int64(0)){$0*100+$1}}
    /// Service named by the header lines, or "" when none is recognized.
    static func service(_ header:String)->String {
        let s=header.lowercased()
        if s.contains("将棋ウォーズ") || s.contains("shogiwars") || s.contains("shogi wars") || s.contains("heroz"){return "将棋ウォーズ"}
        if s.contains("81dojo") || s.contains("81道場"){return "81道場"}
        if s.contains("倶楽部24") || s.contains("俱楽部24") || s.contains("shogidojo") || s.contains("shogi club 24") || s.contains("24将棋"){return "将棋倶楽部24"}
        if s.contains("将棋クエスト") || s.contains("shogiquest") || s.contains("shogi quest"){return "将棋クエスト"}
        if s.contains("lishogi"){return "lishogi"}
        if s.contains("きのあ") || s.contains("kinoa"){return "きのあ将棋"}
        if s.contains("ぴよ将棋") || s.contains("piyo"){return "ぴよ将棋"}
        if s.contains("floodgate"){return "floodgate"}
        return ""
    }
    /// Lower-case NFKC name without leading ▲△ marks.
    static func normalizeName(_ raw:String)->String {
        var s=trim(raw.precomposedStringWithCompatibilityMapping)
        while let first=s.first,"▲△☗☖".contains(first){s=trim(String(s.dropFirst()))}
        return s.lowercased()
    }
    /// Account part of a player field: "alice 三段", "alice(1500)", "▲alice【R1800】" → "alice".
    static func baseName(_ raw:String)->String {
        var s=normalizeName(raw),previous=""
        repeat{previous=s;s=trim(replace(rankTail,replace(bracketTail,s)))}while s != previous && !s.isEmpty
        return s.isEmpty ? normalizeName(raw):s
    }
    /// True when a player field names the account (rank/rating decorations ignored, case-insensitive, never a substring).
    static func sameAccount(_ player:String,_ account:String)->Bool {
        let a=baseName(account);if a.isEmpty || trim(player).isEmpty{return false}
        return normalizeName(player)==normalizeName(account) || baseName(player)==a
    }
    static func digest(_ key:String)->String {
        #if canImport(CryptoKit)
        return SHA256.hash(data:Data(key.utf8)).prefix(12).map{String(format:"%02x",$0)}.joined()
        #else
        var h:UInt64=1469598103934665603;for b in key.utf8{h=(h^UInt64(b))&*1099511628211};return String(h,radix:16)
        #endif
    }
}

/// Personal results from the copied records of the archive. Same rules as Android's KifuStats.java:
/// a game is the user's when exactly one player field names one of their accounts; win rate =
/// wins / (wins + losses); draws, aborted games and records without a result are counted separately.
struct KifuStats {
    enum Result {case win,loss,draw,other}
    static let rolling=20
    static let buckets=["〜40","41-60","61-80","81-100","101-120","121-140","141-160","161〜"]
    static func bucket(_ moves:Int)->Int {moves<=40 ? 0:moves>160 ? 7:(moves-41)/20+1}
    /// The same move ranges in words, for the takeaway sentences.
    static let bucketWords=["40手以下","41〜60手","61〜80手","81〜100手","101〜120手","121〜140手","141〜160手","161手以上"]
    /// Results strip length, the "recent" window of the takeaways, and the months shown.
    static let recentCount=20,lastCount=10,monthCount=12
    static let bandNames=["朝","昼","夜","深夜"],bandHours=["5〜11時","11〜17時","17〜23時","23〜5時"]
    static let weekdayNames=["月","火","水","木","金","土","日"]
    /// Opponent stronger (0), equal (1), weaker (2).
    static let strengthNames=["格上","同格","格下"]
    /// A rating difference below this many points counts as 同格.
    static let ratingEqual=100

    /// One copied record of the archive with its metadata.
    struct Entry {
        let id:String,game:KifuGame,saved:Date
        /// 戦型 judged from the moves, or nil (not from the standard start, or fewer than KifuOpening.minPlies moves).
        var opening:KifuOpening?=nil
        /// Played date when the record has one, else the time it was saved; both as yyyyMMddHHmmss.
        var sortKey:Int64 {
            if game.dateKey != 0{return game.dateKey}
            let c=Calendar.current.dateComponents([.year,.month,.day,.hour,.minute,.second],from:saved)
            let parts:[Int?]=[c.year,c.month,c.day,c.hour,c.minute,c.second]
            return KifuMeta.dateKey(parts.map{Int64($0 ?? 0)})
        }
    }
    /// A copied record as an analysis entry, or nil when it has no text. `result` and `moves` are what
    /// the importer found by replaying the moves: a record ending in mate without a written result still has one.
    static func entry(id:String,source:String,original:String,result:String,moves:Int,saved:Date,positions:[String]=[])->Entry? {
        guard source=="import",!KifuMeta.trim(original).isEmpty,var g=KifuMeta.parse(original) else{return nil}
        if g.outcome == .unknown && g.moves==moves && g.moves>0 {
            if result=="詰み"{g.outcome=KifuMeta.win(g.moves%2==1 ? 1:-1);g.reason="詰み"}
            else if result.hasPrefix("千日手"){g.outcome = .draw;g.reason="千日手"}
        }
        return Entry(id:id,game:g,saved:saved,opening:KifuOpening.of(sfens:positions))
    }

    struct Tally {
        var wins=0,losses=0,draws=0,other=0
        var decided:Int {wins+losses}
        var games:Int {wins+losses+draws+other}
        /// Win rate in [0,1], or nil when there are no decided games.
        var rate:Double? {decided==0 ? nil:Double(wins)/Double(decided)}
        mutating func add(_ r:Result){switch r{case .win:wins+=1;case .loss:losses+=1;case .draw:draws+=1;case .other:other+=1}}
    }
    struct Mine {
        let entry:Entry,side:Int,result:Result
        init(_ entry:Entry,side:Int){self.entry=entry;self.side=side;let w=entry.game.winnerSide;result=entry.game.outcome == .draw ? .draw:w==0 ? .other:w==side ? .win:.loss}
    }
    struct MoveSummary {
        var count=0,min=0,max=0,average=0.0,median=0.0
        init(){}
        init(_ moves:[Int]){count=moves.count;guard count>0 else{return};let s=moves.sorted();average=Double(s.reduce(0,+))/Double(count);min=s[0];max=s[count-1];median=count%2==1 ? Double(s[count/2]):Double(s[count/2-1]+s[count/2])/2}
    }

    var accounts=[String](),filter=""
    var records=0,duplicates=0,unmatched=0,bothMatched=0,filteredOut=0
    var mine=[Mine](),listed=[Entry]()
    var all=Tally(),sente=Tally(),gote=Tally()
    var winBuckets=Array(repeating:0,count:8),lossBuckets=Array(repeating:0,count:8)
    var winMoves=MoveSummary(),lossMoves=MoveSummary()
    var winReasons=[(String,Int)](),lossReasons=[(String,Int)]()
    var groups=[(String,Tally)]()
    var rollingRates=[Double](),cumulative=[Double]()
    var firstDate="",lastDate=""
    /// Same games: running wins minus losses (勝ち越し・貯金).
    var balance=[Int]()
    /// The user's last recentCount games, oldest first (every result).
    var recent=[Mine]()
    /// Signed current streak (+wins, -losses; a draw ends it, games without a result are skipped) and the longest ones.
    var streak=0,longestWins=0,longestLosses=0
    /// The last lastCount decided games.
    var last=Tally()
    /// Played month (yyyy/MM, oldest first, at most monthCount) and the games without a played date.
    var months=[(String,Tally)](),undated=0
    /// By time of day (records with a time) and weekday (records with a date, Monday first).
    var timeBands=Array(repeating:Tally(),count:4),weekdays=Array(repeating:Tally(),count:7),untimed=0
    /// Against stronger / equal / weaker opponents, when both player fields carry comparable ranks or ratings.
    var strength=Array(repeating:Tally(),count:3),compared=0
    /// By the opening (戦型) written in the record, most played first.
    var openings=[(String,Tally)]()
    /// By the 戦型 judged from the moves (KifuOpening): the user's games judged and not judged.
    var styled=0,unstyled=0
    /// Formation from the user's side (formNames), the user's and the opponent's strategy (KifuOpening.styles), 相居飛車 kinds.
    var forms=Array(repeating:Tally(),count:4),myStyles=Array(repeating:Tally(),count:5),opponentStyles=Array(repeating:Tally(),count:5),kinds=Array(repeating:Tally(),count:5)
    static let formNames=["相居飛車","対抗形・自分が居飛車","対抗形・自分が振り飛車","相振り飛車"]
    /// Formation of a judged game from the user's side.
    static func form(_ o:KifuOpening,_ side:Int)->Int {let me=o.style(side),them=o.style(-side);return me==KifuOpening.ibisha ? (them==KifuOpening.ibisha ? 0:1):(them==KifuOpening.ibisha ? 2:3)}

    /// Which side is the user: 1, -1, 0 for none, 2 when both fields match.
    static func side(_ g:KifuGame,_ accounts:[String])->Int {
        var b=false,w=false
        for a in accounts{if KifuMeta.sameAccount(g.black,a){b=true};if KifuMeta.sameAccount(g.white,a){w=true}}
        return b && w ? 2:b ? 1:w ? -1:0
    }
    static func site(_ g:KifuGame)->String {g.service.isEmpty ? "サイト不明":g.service}
    /// Whether a record passes the filter: site:, event:, or a judged 戦型 of the user's games — style: (the
    /// user's strategy), versus: (the opponent's), form: (formNames) or kind: (相居飛車 kind). side is the user's.
    static func accepts(_ e:Entry,_ side:Int,_ filter:String)->Bool {
        let g=e.game
        if filter.isEmpty{return true}
        if filter.hasPrefix("site:"){return site(g)==String(filter.dropFirst(5))}
        if filter.hasPrefix("event:"){return g.group==String(filter.dropFirst(6))}
        let value=filterValue(filter)
        guard let o=e.opening,side==1 || side == -1 else{return false}
        if filter.hasPrefix("style:"){return KifuOpening.styles[o.style(side)]==value}
        if filter.hasPrefix("versus:"){return KifuOpening.styles[o.style(-side)]==value}
        if filter.hasPrefix("form:"){return formNames[form(o,side)]==value}
        if filter.hasPrefix("kind:"){return o.kind>=0 && KifuOpening.kinds[o.kind]==value}
        return true
    }
    static func filterValue(_ filter:String)->String {String(filter[filter.index(after:filter.firstIndex(of:":") ?? filter.startIndex)...])}
    static func filterLabel(_ filter:String)->String {
        if filter.isEmpty{return "すべての棋譜"}
        if filter.hasPrefix("style:"){return "自分が"+filterValue(filter)}
        if filter.hasPrefix("versus:"){return "相手が"+filterValue(filter)}
        return filterValue(filter)
    }
    static func newestFirst(_ entries:[Entry])->[Entry] {entries.sorted{a,b in a.sortKey != b.sortKey ? a.sortKey>b.sortKey:a.id<b.id}}
    /// One entry per game: the same game copied twice (other comments or spacing) is counted once.
    static func unique(_ entries:[Entry])->(entries:[Entry],removed:Int) {
        var seen=Set<String>(),out=[Entry](),removed=0
        for e in newestFirst(entries){if seen.insert(e.game.fingerprint).inserted{out.append(e)}else{removed+=1}}
        return (out,removed)
    }
    init(){}
    init(_ entries:[Entry],accounts:[String],filter:String) {
        self.accounts=accounts;self.filter=filter
        let u=KifuStats.unique(entries);duplicates=u.removed;records=u.entries.count
        var wins=[Int](),losses=[Int](),winCount=[String:Int](),lossCount=[String:Int](),groupTally=[String:Tally]()
        for e in u.entries {
            let g=e.game,side=KifuStats.side(g,accounts)
            guard KifuStats.accepts(e,side,filter) else{filteredOut+=1;continue}
            listed.append(e)
            if side==0{unmatched+=1;continue}
            if side==2{bothMatched+=1;continue}
            let m=Mine(e,side:side);mine.append(m);all.add(m.result)
            if side==1{sente.add(m.result)}else{gote.add(m.result)}
            groupTally[g.group,default:Tally()].add(m.result)
            if m.result == .win{wins.append(g.moves);winBuckets[KifuStats.bucket(g.moves)]+=1;winCount[g.reason,default:0]+=1}
            if m.result == .loss{losses.append(g.moves);lossBuckets[KifuStats.bucket(g.moves)]+=1;lossCount[g.reason,default:0]+=1}
        }
        winMoves=MoveSummary(wins);lossMoves=MoveSummary(losses)
        winReasons=KifuStats.sortedCounts(winCount);lossReasons=KifuStats.sortedCounts(lossCount)
        groups=groupTally.sorted{a,b in a.value.games != b.value.games ? a.value.games>b.value.games:a.key<b.key}.map{($0.key,$0.value)}
        let chronological=mine.reversed().filter{$0.result == .win || $0.result == .loss}
        var total=0
        for (i,m) in chronological.enumerated() {
            if m.result == .win{total+=1};cumulative.append(Double(total)/Double(i+1))
            let from=Swift.max(0,i-KifuStats.rolling+1);let w=chronological[from...i].filter{$0.result == .win}.count
            rollingRates.append(Double(w)/Double(i-from+1))
        }
        if let first=chronological.first,let last=chronological.last{firstDate=first.entry.game.dateText;lastDate=last.entry.game.dateText}
        var running=0
        for m in chronological{running += m.result == .win ? 1:-1;balance.append(running)}
        for m in chronological.suffix(KifuStats.lastCount){last.add(m.result)}
        let oldest=Array(mine.reversed())
        recent=Array(oldest.suffix(KifuStats.recentCount))
        var run=0
        for m in oldest {
            switch m.result{case .win:run=run>0 ? run+1:1;case .loss:run=run<0 ? run-1:-1;case .draw:run=0;case .other:continue}
            longestWins=Swift.max(longestWins,run);longestLosses=Swift.max(longestLosses,-run)
        }
        streak=run
        var byMonth=[String:Tally](),byOpening=[String:Tally]()
        for m in oldest {
            let g=m.entry.game
            if g.dateKey==0{undated+=1;untimed+=1}
            else{
                let d=g.dateKey,year=Int(d/10_000_000_000),month=Int(d/100_000_000%100),day=Int(d/1_000_000%100),hour=Int(d/10_000%100)
                byMonth[String(format:"%04d/%02d",year,month),default:Tally()].add(m.result)
                weekdays[KifuStats.weekday(year,month,day)].add(m.result)
                if KifuStats.hasTime(g){timeBands[KifuStats.timeBand(hour)].add(m.result)}else{untimed+=1}
            }
            if let k=KifuStats.compare(KifuStats.strength(g.player(m.side)),KifuStats.strength(g.player(-m.side))){strength[k].add(m.result);compared+=1}
            if !g.opening.isEmpty{byOpening[g.opening,default:Tally()].add(m.result)}
            if let o=m.entry.opening {
                styled+=1;forms[KifuStats.form(o,m.side)].add(m.result);myStyles[o.style(m.side)].add(m.result);opponentStyles[o.style(-m.side)].add(m.result)
                if o.kind>=0{kinds[o.kind].add(m.result)}
            }else{unstyled+=1}
        }
        months=byMonth.sorted{$0.key<$1.key}.suffix(KifuStats.monthCount).map{($0.key,$0.value)}
        openings=byOpening.sorted{a,b in a.value.games != b.value.games ? a.value.games>b.value.games:a.key<b.key}.map{($0.key,$0.value)}
    }
    /// Monday 0 … Sunday 6 (Sakamoto's method on the proleptic Gregorian calendar).
    static func weekday(_ year:Int,_ m:Int,_ d:Int)->Int {
        let t=[0,3,2,5,0,3,5,1,4,6,2,4];let y=m<3 ? year-1:year
        let sunday=((y+y/4-y/100+y/400+t[m-1]+d)%7+7)%7;return (sunday+6)%7
    }
    /// 朝 5–10時台, 昼 11–16時台, 夜 17–22時台, 深夜 23–4時台.
    static func timeBand(_ hour:Int)->Int {hour>=5 && hour<11 ? 0:hour>=11 && hour<17 ? 1:hour>=17 && hour<23 ? 2:3}
    static func hasTime(_ g:KifuGame)->Bool {g.dateText.count>10}
    private static let ratingTail=try! NSRegularExpression(pattern:#"(?:[(\[【]\s*r?\s*([0-9]{3,4})(?:\.[0-9]+)?\s*[)\]】]|\s+r?([0-9]{3,4})(?:\.[0-9]+)?)$"#,options:[.caseInsensitive])
    private static let rankWord=try! NSRegularExpression(pattern:#"\s+(初|[一二三四五六七八九十]{1,3}|[0-9]{1,2})(段|級)$"#)
    /// (1, rating) or (2, rank) from a player field's decoration (n段 → n, n級 → 1-n), or nil.
    static func strength(_ raw:String)->(kind:Int,value:Int)? {
        let s=KifuMeta.trim(raw.precomposedStringWithCompatibilityMapping)
        if let m=KifuMeta.groups(ratingTail,s),let n=Int(m[1].isEmpty ? m[2]:m[1]){return (1,n)}
        guard let m=KifuMeta.groups(rankWord,s),let n=number(m[1]),n>0 else{return nil}
        return (2,m[2]=="段" ? n:1-n)
    }
    private static func number(_ s:String)->Int? {
        if s=="初"{return 1};if let n=Int(s){return n}
        let digits=Array("一二三四五六七八九"),c=Array(s)
        func value(_ ch:Character)->Int {(digits.firstIndex(of:ch) ?? -1)+1}
        guard let ten=c.firstIndex(of:"十") else{return c.count==1 ? value(c[0]):nil}
        return (ten==0 ? 1:value(c[0]))*10+(ten==c.count-1 ? 0:value(c[ten+1]))
    }
    /// 0 stronger, 1 equal, 2 weaker opponent, or nil when the two decorations cannot be compared.
    static func compare(_ me:(kind:Int,value:Int)?,_ opponent:(kind:Int,value:Int)?)->Int? {
        guard let me,let opponent,me.kind==opponent.kind else{return nil}
        let d=opponent.value-me.value
        if me.kind==1{return d>=ratingEqual ? 0:d <= -ratingEqual ? 2:1}
        return d>0 ? 0:d<0 ? 2:1
    }

    /// Plain-language takeaways, each only when there are enough games to say it. Android writes the same sentences.
    func insights()->[String] {
        var out=[String]();let p=KifuStats.percent
        if all.decided>=KifuStats.lastCount,let lr=last.rate,let ar=all.rate {
            let d=KifuStats.points(lr-ar),head="直近\(KifuStats.lastCount)局は\(last.wins)勝\(last.losses)敗（\(p(lr))）で、通算の勝率（\(p(ar))）"
            out.append(abs(d)<5 ? head+"とほぼ同じです。":head+"より\(KifuStats.one(abs(d)))ポイント\(d>0 ? "高い":"低い")です。")
        }
        if all.decided>=5 {
            let longest="最長連勝\(longestWins)・最長連敗\(longestLosses)"
            out.append(streak>=2 ? "いま\(streak)連勝中です（\(longest)）。":streak <= -2 ? "いま\(-streak)連敗中です（\(longest)）。":"最長連勝は\(longestWins)、最長連敗は\(longestLosses)です。")
        }
        if sente.decided>=3,gote.decided>=3,let rs=sente.rate,let rg=gote.rate {
            let d=KifuStats.points(rs-rg),ps=p(rs),pg=p(rg)
            out.append(abs(d)<5 ? "先手（\(ps)）と後手（\(pg)）の勝率はほぼ同じです。":d>0 ? "先手の勝率（\(ps)）が後手（\(pg)）より\(KifuStats.one(d))ポイント高いです。":"後手の勝率（\(pg)）が先手（\(ps)）より\(KifuStats.one(-d))ポイント高いです。")
        }
        if all.losses>=3 {
            var most=0;for i in 1..<lossBuckets.count where lossBuckets[i]>lossBuckets[most]{most=i}
            out.append("負けた将棋は\(KifuStats.bucketWords[most])が最も多く、\(lossBuckets[most])局です。")
            out.append("負け方は"+lossReasons.prefix(2).map{"\($0.0)が\($0.1)局（\(KifuStats.share($0.1,all.losses))%）"}.joined(separator:"、")+"です。")
        }
        if compared>=3 {
            out.append("相手の段級・レートとの比較では"+(0..<3).filter{strength[$0].games>0}.map{"、\(KifuStats.strengthNames[$0])に\(strength[$0].wins)勝\(strength[$0].losses)敗"}.joined()+"です。")
        }
        var best = -1,bands=0
        for k in 0..<4 {
            guard timeBands[k].decided>=3,let r=timeBands[k].rate else{continue}
            bands+=1;if best<0 || r>(timeBands[best].rate ?? 0){best=k}
        }
        if bands>=2{out.append("勝率が最も高い時間帯は\(KifuStats.bandNames[best])（\(KifuStats.bandHours[best])）の\(p(timeBands[best].rate))です。")}
        if styled>0 {
            var top=0;for k in 1..<myStyles.count where myStyles[k].games>myStyles[top].games{top=k}
            if myStyles[top].games>=3,let r=myStyles[top].rate{out.append("指し手から判定した自分の戦法は\(KifuOpening.styles[top])が最も多く\(myStyles[top].games)局、勝率\(p(r))です。")}
            var worst = -1,styles=0
            for k in 0..<opponentStyles.count {
                guard opponentStyles[k].decided>=3,let r=opponentStyles[k].rate else{continue}
                styles+=1;if worst<0 || r<(opponentStyles[worst].rate ?? 0){worst=k}
            }
            if styles>=2{let t=opponentStyles[worst];out.append("相手の戦法では、\(KifuOpening.styles[worst])を相手にした勝率が最も低く\(p(t.rate))（\(t.wins)勝\(t.losses)敗）です。")}
        }
        if let top=openings.first,top.1.games>=2,let r=top.1.rate{out.append("棋譜に記載の戦型では\(top.0)が最も多く\(top.1.games)局、勝率\(p(r))です。")}
        return out
    }
    /// Percentage points rounded half up to one decimal (the same arithmetic on Android).
    static func points(_ rateDifference:Double)->Double {(rateDifference*1000+0.5).rounded(.down)/10}
    static func share(_ n:Int,_ total:Int)->Int {Int((100*Double(n)/Double(total)+0.5).rounded(.down))}
    static func one(_ x:Double)->String {String(format:"%.1f",x)}
    static func sortedCounts(_ counts:[String:Int])->[(String,Int)] {counts.sorted{a,b in a.value != b.value ? a.value>b.value:a.key<b.key}.map{($0.key,$0.value)}}

    /// Player names in the records by frequency (rank and rating decorations removed), to suggest the user's accounts.
    static func candidateNames(_ entries:[Entry])->[(String,Int)] {
        var counts=[String:Int](),display=[String:String](),order=[String]()
        for e in unique(entries).entries {for raw in [e.game.black,e.game.white] where !KifuMeta.trim(raw).isEmpty {
            let key=KifuMeta.baseName(raw);if key.isEmpty{continue}
            if counts[key]==nil{order.append(key);display[key]=displayBase(raw)};counts[key,default:0]+=1
        }}
        return order.map{(display[$0]!,counts[$0]!)}.sorted{a,b in a.1 != b.1 ? a.1>b.1:a.0.lowercased()<b.0.lowercased()}
    }
    /// Base name in its original letter case.
    static func displayBase(_ raw:String)->String {
        let base=KifuMeta.baseName(raw);var norm=KifuMeta.trim(raw.precomposedStringWithCompatibilityMapping)
        while let first=norm.first,"▲△☗☖".contains(first){norm=KifuMeta.trim(String(norm.dropFirst()))}
        let lower=norm.lowercased()
        return lower.count==norm.count && lower.hasPrefix(base) ? String(norm.prefix(base.count)):base
    }
    /// Whole percent for chart labels ("57%"), rounded half up like percent().
    static func whole(_ rate:Double?)->String {rate.map{"\(Int(($0*100+0.5).rounded(.down)))%"} ?? "―"}
    /// A wins-minus-losses count with its sign ("+3", "−4", "±0").
    static func signed(_ n:Int)->String {n>0 ? "+\(n)":n<0 ? "−\(-n)":"±0"}
    /// Rounded half up to one decimal, so Android and iOS always print the same value.
    static func percent(_ rate:Double?)->String {rate.map{String(format:"%.1f%%",($0*1000+0.5).rounded(.down)/10)} ?? "―"}
    static func word(_ r:Result)->String {switch r{case .win:return "勝ち";case .loss:return "負け";case .draw:return "引き分け";case .other:return "結果なし"}}
}

/// 戦型 of a copied record, judged from its moves (the archive keeps every position). Android has the same
/// rules in KifuOpening.java (the rules are written out there); tests/fixtures/opening_games.txt holds real openings.
struct KifuOpening: Equatable {
    static let start="lnsgkgsnl/1r5b1/ppppppppp/9/9/9/PPPPPPPPP/1B5R1/LNSGKGSNL"
    static let minPlies=20,rookPlies=30,shapePlies=40
    static let ibisha=0
    static let styles=["居飛車","中飛車","四間飛車","三間飛車","向かい飛車"]
    /// 相居飛車 kinds, in the order they are tested.
    static let yokofu=0,aigakari=1,kakugawari=2,yagura=3,other=4
    static let kinds=["横歩取り","相掛かり","角換わり","矢倉","その他の相居飛車"]
    /// Strategy of sente and gote (index of styles), and the 相居飛車 kind or -1.
    let black:Int,white:Int,kind:Int
    func style(_ side:Int)->Int {side==1 ? black:white}
    /// "先手 居飛車・後手 四間飛車（対抗形）", or the 相居飛車 kind.
    var describe:String {
        if kind==KifuOpening.other{return KifuOpening.kinds[kind]}
        if kind>=0{return KifuOpening.kinds[kind]+"（相居飛車）"}
        return "先手 \(KifuOpening.styles[black])・後手 \(KifuOpening.styles[white])（\(black != KifuOpening.ibisha && white != KifuOpening.ibisha ? "相振り飛車":"対抗形")）"
    }
    /// The archive's positions: full SFEN strings ("board side hands ply").
    static func of(sfens:[String])->KifuOpening? {
        var boards=[String](),hands=[String]()
        for s in sfens{let p=s.split(separator:" ",omittingEmptySubsequences:false);guard p.count>=3 else{return nil};boards.append(String(p[0]));hands.append(String(p[2]))}
        return of(boards:boards,hands:hands)
    }
    /// The opening of a game from its positions (SFEN board field and SFEN hands of each), or nil.
    static func of(boards:[String],hands:[String])->KifuOpening? {
        guard !boards.isEmpty,boards.count==hands.count,boards[0]==start else{return nil}
        let plies=boards.count-1;guard plies>=minPlies else{return nil}
        var count=[Array(repeating:0,count:10),Array(repeating:0,count:10)],last=count,swung=[false,false]
        for i in 0...min(plies,rookPlies) {
            guard let g=grid(boards[i]) else{return nil}
            var sente = -1,gote = -1,nSente=0,nGote=0
            for k in 0..<81{if g[k]=="R" || g[k]=="+R"{nSente+=1;sente=k}else if g[k]=="r" || g[k]=="+r"{nGote+=1;gote=k}}
            if nSente != 1 || nGote != 1{break}
            if g[sente]=="R"{let f=9-sente%9,r=sente/9+1;if r>=6{count[0][f]+=1;last[0][f]=i};if r==8 && f>=5 && f<=8{swung[0]=true}}
            if g[gote]=="r"{let f=9-gote%9,r=gote/9+1;if r<=4{count[1][f]+=1;last[1][f]=i};if r==2 && f>=2 && f<=5{swung[1]=true}}
        }
        var style=[0,0]
        for side in 0..<2 where swung[side] {
            var best = -1
            for f in (side==0 ? 5...8:2...5) where best<0 || count[side][f]>count[side][best] || count[side][f]==count[side][best] && last[side][f]>last[side][best]{best=f}
            style[side]=side==0 ? best-4:6-best
        }
        var kind = -1
        if style[0]==ibisha && style[1]==ibisha {
            kind=other
            guard var before=grid(boards[0]) else{return nil}
            for i in stride(from:1,through:min(plies,shapePlies),by:1) {
                guard let g=grid(boards[i]) else{return nil};let h=hands[i]
                func at(_ b:[String],_ f:Int,_ r:Int)->String {b[(r-1)*9+9-f]}
                if at(g,3,4)=="R" && at(before,3,4)=="p" || at(g,7,6)=="r" && at(before,7,6)=="P"{kind=yokofu;break}
                if at(g,2,4)=="R" && at(g,7,7)=="P" || at(g,8,6)=="r" && at(g,3,3)=="p"{kind=aigakari;break}
                if h.contains("B") && h.contains("b"){kind=kakugawari;break}
                if at(g,7,7)=="S" && at(g,7,8)=="G" && ["G","S"].contains(at(g,6,7)) || at(g,3,3)=="s" && at(g,3,2)=="g" && ["g","s"].contains(at(g,4,3)){kind=yagura;break}
                before=g
            }
        }
        return KifuOpening(black:style[0],white:style[1],kind:kind)
    }
    /// Squares of an SFEN board, index (rank-1)*9+(9-file), "" when empty; nil for a malformed board.
    static func grid(_ board:String)->[String]? {
        var out=Array(repeating:"",count:81);let rows=board.split(separator:"/",omittingEmptySubsequences:false);guard rows.count==9 else{return nil}
        for (r,row) in rows.enumerated() {
            var c=0,promoted=false
            for ch in row {
                if let n=ch.wholeNumberValue,!promoted,n>=1{c+=n;continue}
                if ch=="+"{if promoted{return nil};promoted=true;continue}
                guard c<9,ch.isLetter else{return nil}
                out[r*9+c]=(promoted ? "+":"")+String(ch);c+=1;promoted=false
            }
            guard c==9,!promoted else{return nil}
        }
        return out
    }
}
