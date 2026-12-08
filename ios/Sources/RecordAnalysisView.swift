import SwiftUI

/// 成績分析: the copied records of the archive analysed by the player names written in them, as on Android
/// (RecordAnalysisActivity / AnalysisView). The user picks their account names (several services at once); the
/// page shows, in sections, the overall record (win-rate donut, key numbers, plain-language takeaways), recent
/// form (last 20 results, wins minus losses, win-rate trend, per month), how games are won and lost (sente/gote
/// donuts, moves of losses and wins, how games ended), opponents and timing (opponent strength, time of day,
/// weekday), 戦型 judged from the moves (formation, own and opponent strategy, 相居飛車 kinds; a row narrows the
/// page) and the 戦型 written in the records, per-event results and the list of records. A record opens in the
/// study mode through `onOpen`.
struct RecordAnalysisView:View {
    let records:[GameRecord]
    var onOpen:(String)->Void
    @Environment(\.dismiss) private var dismiss
    @State private var entries=[KifuStats.Entry]()
    @State private var withoutText=0
    @State private var loaded=false
    @State private var accounts=AnalysisSettings.accounts()
    @State private var filter=AnalysisSettings.filter()
    @State private var stats=KifuStats()
    /// The user's games without the filter: the 戦型 choices of the filter menu.
    @State private var base=KifuStats()
    @State private var editingAccounts=false
    @State private var choosingFilter=false
    @State private var detail:AnalysisDetail?
    @State private var scrollTick=0

    var body:some View {
        NavigationStack {
            ScrollViewReader {proxy in
                ScrollView {page.padding(.horizontal,8).padding(.bottom,28).frame(maxWidth:650).frame(maxWidth:.infinity)}
                    .onChange(of:scrollTick){_ in proxy.scrollTo("analysis_top",anchor:.top)}
            }
            .background(AnalysisInk.page.ignoresSafeArea())
            .navigationTitle("成績分析").navigationBarTitleDisplayMode(.inline)
            .toolbar {toolbar}
        }
        .sheet(isPresented:$editingAccounts){AnalysisAccountsView(candidates:KifuStats.candidateNames(entries),accounts:accounts){setAccounts($0)}}
        .confirmationDialog("集計する棋譜",isPresented:$choosingFilter,titleVisibility:.visible){filterButtons}
        .alert("棋譜の詳細",isPresented:detailShown,presenting:detail){d in
            Button("検討で開く"){onOpen(d.entry.id);dismiss()}
            Button("閉じる",role:.cancel){}
        }message:{d in Text(AnalysisText.detail(d.entry,side:d.side,accounts:accounts))}
        .task {await load()}
    }

    @ToolbarContentBuilder var toolbar:some ToolbarContent {
        ToolbarItem(placement:.navigationBarLeading){Button("閉じる"){dismiss()}.accessibilityIdentifier("analysis_close")}
        ToolbarItemGroup(placement:.navigationBarTrailing){
            Button("自分の名前"){editingAccounts=true}.disabled(!loaded).accessibilityIdentifier("analysis_accounts")
            Button(filter.isEmpty ? "絞り込み":"絞り込み中"){choosingFilter=true}.disabled(!loaded).accessibilityIdentifier("analysis_filter")
        }
    }
    var detailShown:Binding<Bool> {Binding(get:{detail != nil},set:{if !$0{detail=nil}})}
    func show(_ entry:KifuStats.Entry,_ side:Int){detail=AnalysisDetail(entry:entry,side:side)}

    @ViewBuilder var page:some View {
        VStack(alignment:.leading,spacing:10) {
            Text(statusLine).font(AppFonts.style(14,.footnote)).foregroundStyle(AnalysisInk.ink2).padding(.top,10)
                .id("analysis_top").accessibilityIdentifier("record_analysis_status")
            if !loaded {
                ProgressView().tint(AnalysisInk.ink).frame(maxWidth:.infinity).padding(40)
            }else if stats.records==0 {
                AnalysisEmptyCard(withoutText:withoutText)
            }else{
                AnalysisSummaryCard(stats:stats,accounts:accounts){editingAccounts=true}
                if !stats.mine.isEmpty {
                    AnalysisInsightsCard(insights:stats.insights())
                    recentSection
                    playSection
                    contextSection
                    styleSection
                    AnalysisSection(title:"棋戦別・棋譜一覧")
                    AnalysisGroupsCard(stats:stats){setFilter("event:"+$0)}
                }
                AnalysisListCard(stats:stats,accounts:accounts){show($0,$1)}
            }
        }
    }
    var recentSection:some View {
        VStack(alignment:.leading,spacing:10) {
            AnalysisSection(title:"最近の調子")
            AnalysisFormCard(stats:stats){show($0,$1)}
            AnalysisBalanceCard(stats:stats)
            AnalysisTrendCard(stats:stats)
            if !stats.months.isEmpty {AnalysisMonthsCard(stats:stats)}
        }
    }
    var playSection:some View {
        VStack(alignment:.leading,spacing:10) {
            AnalysisSection(title:"勝ち方・負け方")
            AnalysisSidesCard(stats:stats)
            AnalysisMovesCard(stats:stats)
            AnalysisReasonsCard(stats:stats)
        }
    }
    var hasTimes:Bool {stats.weekdays.contains{$0.games>0}}
    @ViewBuilder var contextSection:some View {
        if stats.compared>0 || hasTimes {
            VStack(alignment:.leading,spacing:10) {
                AnalysisSection(title:"相手の強さ・時間帯")
                if stats.compared>0 {AnalysisStrengthCard(stats:stats)}
                if hasTimes {AnalysisTimesCard(stats:stats)}
            }
        }
    }
    /// 戦型 judged from the moves of every game (KifuOpening), then the 戦型 written in the records.
    var styleSection:some View {
        VStack(alignment:.leading,spacing:10) {
            AnalysisSection(title:"戦型（指し手から判定）")
            if stats.styled==0 {
                AnalysisCard(title:"戦型",subtitle:AnalysisText.styleNote(stats)){EmptyView()}
            }else{
                AnalysisStyleCard(title:"対局の形",note:AnalysisText.styleNote(stats),names:KifuStats.formNames,tallies:stats.forms,prefix:"form:",id:"analysis_forms"){setFilter($0)}
                AnalysisStyleCard(title:"自分の戦法",note:AnalysisText.myNote,names:KifuOpening.styles,tallies:stats.myStyles,prefix:"style:",id:"analysis_my_styles"){setFilter($0)}
                AnalysisStyleCard(title:"相手の戦法",note:AnalysisText.opponentNote,names:KifuOpening.styles,tallies:stats.opponentStyles,prefix:"versus:",id:"analysis_opponent_styles"){setFilter($0)}
                if stats.forms[0].games>0 {
                    AnalysisStyleCard(title:"相居飛車の内訳",note:AnalysisText.kindsNote,names:KifuOpening.kinds,tallies:stats.kinds,prefix:"kind:",id:"analysis_kinds"){setFilter($0)}
                }
            }
            if !stats.openings.isEmpty {AnalysisOpeningsCard(stats:stats)}
        }
    }
    var statusLine:String {
        !loaded ? "棋譜を読み込み中…":stats.records==0 ? "コピーした棋譜がまだありません":"コピーした棋譜 \(stats.records)局から集計（アプリ内の対局は含みません）"
    }
    @ViewBuilder var filterButtons:some View {
        ForEach(filterOptions,id:\.value){option in Button(option.label){setFilter(option.value)}}
        Button("閉じる",role:.cancel){}
    }
    /// すべての棋譜, every site and every event of the copied records with their number of games, then the 戦型
    /// judged from the moves of the user's games (only once the names are set).
    var filterOptions:[AnalysisFilterOption] {
        var sites=[(String,Int)](),events=[(String,Int)]()
        func add(_ list:inout [(String,Int)],_ key:String){if let i=list.firstIndex(where:{$0.0==key}){list[i].1+=1}else{list.append((key,1))}}
        for e in KifuStats.unique(entries).entries {add(&sites,KifuStats.site(e.game));add(&events,e.game.group)}
        var options=[AnalysisFilterOption(label:"すべての棋譜",value:"")]
        options+=sites.map{AnalysisFilterOption(label:"サイト：\($0.0)（\($0.1)局）",value:"site:"+$0.0)}
        options+=events.map{AnalysisFilterOption(label:"棋戦：\($0.0)（\($0.1)局）",value:"event:"+$0.0)}
        func styles(_ head:String,_ prefix:String,_ names:[String],_ t:[KifuStats.Tally]) {
            for k in names.indices where t[k].games>0 {options.append(AnalysisFilterOption(label:"\(head)\(names[k])（\(t[k].games)局）",value:prefix+names[k]))}
        }
        styles("対局の形：","form:",KifuStats.formNames,base.forms)
        styles("自分の戦法：","style:",KifuOpening.styles,base.myStyles)
        styles("相手の戦法：","versus:",KifuOpening.styles,base.opponentStyles)
        styles("相居飛車：","kind:",KifuOpening.kinds,base.kinds)
        return options.map{AnalysisFilterOption(label:($0.value==filter ? "✓ ":"")+$0.label,value:$0.value)}
    }

    @MainActor func load() async {
        guard !loaded else{return}
        let records=self.records
        let result=await Task.detached(priority:.userInitiated){KifuStats.entries(records)}.value
        entries=result.entries;withoutText=result.withoutText;loaded=true;recompute()
        // First visit: ask for the names once this sheet has finished appearing.
        if accounts.isEmpty && !entries.isEmpty {try? await Task.sleep(nanoseconds:500_000_000);if accounts.isEmpty{editingAccounts=true}}
    }
    func recompute(){stats=KifuStats(entries,accounts:accounts,filter:filter);base=filter.isEmpty ? stats:KifuStats(entries,accounts:accounts,filter:"")}
    func setAccounts(_ chosen:[String]){accounts=chosen;AnalysisSettings.save(accounts:accounts,filter:filter);recompute();scrollTick+=1}
    func setFilter(_ value:String){filter=value;AnalysisSettings.save(accounts:accounts,filter:filter);recompute();scrollTick+=1}
}

struct AnalysisDetail {let entry:KifuStats.Entry,side:Int}
struct AnalysisFilterOption {let label:String,value:String}

/// Text sizes of the page in points, the same steps as Android's AnalysisView (XS 12 … SECTION 18.5).
enum AnalysisSize {
    static let xs:CGFloat=12,sm:CGFloat=12.5,body:CGFloat=14,label:CGFloat=14.5,title:CGFloat=17,section:CGFloat=19
}

/// Colors of the analysis page, shared with Android's AnalysisView (checked for color-vision deficiency and contrast
/// on the card color): win blue, loss orange, neutral gray for draws and records without a result.
enum AnalysisInk {
    static let win=rgb(0x338ced),loss=rgb(0xe76624),neutral=rgb(0x8f8a84),track=rgb(0x4a3c36),card=rgb(0x241815)
    static let grid=rgb(0x47362f),base=rgb(0xa99c90),ink=rgb(0xf6f1ea),ink2=rgb(0xcac4bb),head=rgb(0xffe3ae)
    static let page=rgb(0x400e12),edge=rgb(0xd8b46a).opacity(0.4),rule=rgb(0x4a3a32),none=rgb(0x3d302a),mid=rgb(0xe9e2d6)
    static let chip=rgb(0x33241f),stripe=rgb(0x2c1e1a)
    static func rgb(_ v:UInt32)->Color {Color(red:Double((v>>16)&255)/255,green:Double((v>>8)&255)/255,blue:Double(v&255)/255)}
    static func color(_ r:KifuStats.Result)->Color {switch r{case .win:return win;case .loss:return loss;case .draw,.other:return neutral}}
}

/// Texts shared by the cards.
enum AnalysisText {
    static func record(_ t:KifuStats.Tally)->String {"\(t.wins)勝\(t.losses)敗"+(t.draws+t.other>0 ? "他\(t.draws+t.other)":"")}
    static func one(_ x:Double)->String {abs(x-x.rounded())<1e-9 ? String(Int(x.rounded())):String(format:"%.1f",x)}
    static func dateOnly(_ s:String)->String {s.split(separator:" ").first.map(String.init) ?? s}
    static func name(_ s:String)->String {s.isEmpty ? "（名前なし）":s}
    static func glyph(_ r:KifuStats.Result)->String {switch r{case .win:return "勝";case .loss:return "負";case .draw:return "分";case .other:return "他"}}
    /// Top of a count axis: a round number at or above the largest value.
    static func niceMax(_ value:Int)->Int {[1,2,4,8,12,16,20,40,60,80,100,200,400,600,800,1000].first{$0>=value} ?? (value+399)/400*400}
    static func result(_ g:KifuGame)->String {
        switch g.outcome {
        case .blackWin:return "先手の勝ち（\(g.reason)）"
        case .whiteWin:return "後手の勝ち（\(g.reason)）"
        case .draw:return "引き分け（\(g.reason)）"
        case .aborted:return "中断"
        case .unknown:return "結果の記載なし"
        }
    }
    static func detail(_ e:KifuStats.Entry,side:Int,accounts:[String])->String {
        let g=e.game;var lines=[String]()
        if !g.dateText.isEmpty{lines.append("日時："+g.dateText)}
        if !g.event.isEmpty{lines.append("棋戦："+g.event)}
        if !g.service.isEmpty{lines.append("サイト："+g.service)}
        if !g.timeControl.isEmpty{lines.append("持ち時間："+g.timeControl)}
        let black=g.black.isEmpty ? "（記載なし）":g.black,white=g.white.isEmpty ? "（記載なし）":g.white
        lines.append("先手："+black+(side==1 || side==2 ? "（自分）":""))
        lines.append("後手："+white+(side == -1 || side==2 ? "（自分）":""))
        lines.append("結果：\(result(g))・\(g.moves)手")
        if side==1 || side == -1 {lines.append("自分の結果："+KifuStats.word(KifuStats.Mine(e,side:side).result))}
        else if side==2 {lines.append("先手・後手とも自分の名前のため集計していません")}
        else {lines.append(accounts.isEmpty ? "自分の名前が未設定です":"自分の名前がないため集計していません")}
        lines.append("戦型（指し手から判定）："+(e.opening?.describe ?? "判定なし（平手で20手以上の棋譜のみ）"))
        if !g.opening.isEmpty{lines.append("戦型（棋譜に記載）："+g.opening)}
        return lines.joined(separator:"\n")
    }
    /// The judged 戦型 of a listed game in one line, from the user's side when it is the user's game (as on Android).
    static func styleLabel(_ e:KifuStats.Entry,_ side:Int)->String {
        guard let o=e.opening else{return "戦型：判定なし"}
        if o.kind>=0 {return "戦型："+KifuOpening.kinds[o.kind]+(o.kind==KifuOpening.other ? "":"（相居飛車）")}
        if side==1 || side == -1 {return "戦型：自分 \(KifuOpening.styles[o.style(side)]) × 相手 \(KifuOpening.styles[o.style(-side)])"}
        return "戦型：▲\(KifuOpening.styles[o.black]) × △\(KifuOpening.styles[o.white])"
    }
    static func styleNote(_ s:KifuStats)->String {
        if s.styled==0 {return "判定できる対局がありません。平手で20手以上の棋譜について、序盤の飛車の位置と駒組みから判定します（\(s.unstyled)局は対象外）。"}
        return "平手で20手以上の自分の対局\(s.styled)局を、最初の30手の飛車の位置（振り飛車か）と駒組みから判定"+(s.unstyled>0 ? "（短い・平手でない\(s.unstyled)局は除く）":"")+"。タップで絞り込み"
    }
    static let myNote="自分が指した戦法ごとの勝率。タップで絞り込み",opponentNote="相手が指した戦法ごとの自分の勝率。タップで絞り込み"
    static let kindsNote="最初の40手の形で分類。横歩取り＝飛車で3四（7六）の歩を取る、相掛かり＝角道を開けずに飛車先の歩を交換、角換わり＝角を交換、矢倉＝銀と金2枚の矢倉の形。タップで絞り込み"
}

/// Drawing helpers of the chart canvases.
enum AnalysisDraw {
    static func label(_ s:String,_ size:CGFloat,_ color:Color=AnalysisInk.ink2,bold:Bool=false)->Text {Text(verbatim:s).font(AppFonts.ui(size,bold:bold)).foregroundColor(color)}
    static func line(_ a:CGPoint,_ b:CGPoint)->Path {var p=Path();p.move(to:a);p.addLine(to:b);return p}
    /// Count grid in quarters, labelled at 0, half and the top.
    static func grid(_ context:GraphicsContext,_ plot:CGRect,_ top:Int) {
        for i in 0...4 {
            let y=plot.maxY-plot.height*CGFloat(i)/4
            context.stroke(line(CGPoint(x:plot.minX,y:y),CGPoint(x:plot.maxX,y:y)),with:.color(i==0 ? AnalysisInk.base:AnalysisInk.grid),lineWidth:i==0 ? 1:0.6)
            if i%2==0 && top*i%4==0 {context.draw(label("\(top*i/4)",11),at:CGPoint(x:plot.minX-5,y:y),anchor:.trailing)}
        }
    }
    /// Stacked column of wins (bottom), losses and the rest with a small gap between parts and a rounded top; returns its top.
    static func stack(_ context:GraphicsContext,_ x0:CGFloat,_ x1:CGFloat,_ plot:CGRect,_ top:Int,_ t:KifuStats.Tally)->CGFloat {
        let parts=[(t.wins,AnalysisInk.win),(t.losses,AnalysisInk.loss),(t.draws+t.other,AnalysisInk.neutral)]
        let last=parts.lastIndex{$0.0>0} ?? -1,unit=plot.height/CGFloat(top)
        var base=plot.maxY
        for (i,p) in parts.enumerated() where p.0>0 {
            let h=unit*CGFloat(p.0),y0=base-h
            if i==last {
                context.fill(Path(roundedRect:CGRect(x:x0,y:y0,width:x1-x0,height:h),cornerRadius:2.5),with:.color(p.1))
                context.fill(Path(CGRect(x:x0,y:max(y0,base-2.5),width:x1-x0,height:min(2.5,h))),with:.color(p.1))
            }else{
                let gap=min(1.5,h/3);context.fill(Path(CGRect(x:x0,y:y0+gap,width:x1-x0,height:h-gap)),with:.color(p.1))
            }
            base=y0
        }
        return base
    }
    /// Arc as a polyline (degrees, 0 = right, clockwise on screen), so the direction never depends on the flipped y axis.
    static func arc(_ c:CGPoint,_ r:CGFloat,from:Double,to:Double)->Path {
        var p=Path();let steps=max(2,Int((to-from)/2)+1)
        for i in 0...steps {
            let a=(from+(to-from)*Double(i)/Double(steps))*Double.pi/180,q=CGPoint(x:c.x+r*CGFloat(cos(a)),y:c.y+r*CGFloat(sin(a)))
            if i==0{p.move(to:q)}else{p.addLine(to:q)}
        }
        if to-from>=360{p.closeSubpath()}
        return p
    }
}

/// Rounded dark card with a gold hairline, an optional title, note, 勝ち・負け legend and subtitle.
struct AnalysisCard<Content:View>:View {
    var title:String?=nil
    var note:String?=nil
    /// 0 none, 2 勝ち・負け, 3 勝ち・負け・引分他.
    var legend=0
    var subtitle:String?=nil
    @ViewBuilder var content:Content
    var body:some View {
        VStack(alignment:.leading,spacing:10) {
            if title != nil || note != nil {
                HStack(alignment:.firstTextBaseline) {
                    // On the narrowest phones a long title shrinks a little rather than wrapping beside its note.
                    if let title{Text(title).font(AppFonts.ui(AnalysisSize.title,bold:true)).foregroundStyle(AnalysisInk.head).lineLimit(1).minimumScaleFactor(0.8)}
                    Spacer(minLength:8)
                    if let note{Text(note).font(AppFonts.ui(AnalysisSize.sm,bold:true)).foregroundStyle(AnalysisInk.ink).lineLimit(1).layoutPriority(1)}
                }
            }
            if let subtitle{Text(subtitle).font(AppFonts.ui(AnalysisSize.sm)).foregroundStyle(AnalysisInk.ink2)}
            // The legend gets its own row so a long title never squeezes it on a narrow phone.
            if legend>0 {AnalysisLegend(rest:legend==3)}
            content
        }
        .padding(13).frame(maxWidth:.infinity,alignment:.leading)
        .background(RoundedRectangle(cornerRadius:12).fill(AnalysisInk.card))
        .overlay(RoundedRectangle(cornerRadius:12).strokeBorder(AnalysisInk.edge,lineWidth:0.8))
    }
}

struct AnalysisSection:View {
    let title:String
    var body:some View {Text(title).font(AppFonts.ui(AnalysisSize.section,bold:true)).foregroundStyle(AnalysisInk.head).padding(.top,8)}
}

struct AnalysisSwatch:View {
    let color:Color
    var body:some View {RoundedRectangle(cornerRadius:2).fill(color).frame(width:11,height:11)}
}

struct AnalysisLegend:View {
    var rest=false
    var body:some View {
        HStack(spacing:10) {
            item("勝ち",AnalysisInk.win);item("負け",AnalysisInk.loss)
            if rest {item("引分・他",AnalysisInk.neutral)}
        }.accessibilityHidden(true)
    }
    func item(_ s:String,_ c:Color)->some View {HStack(spacing:5){AnalysisSwatch(color:c);Text(s).font(AppFonts.ui(AnalysisSize.sm)).foregroundStyle(AnalysisInk.ink)}}
}

/// Ring of wins and losses (the two parts of the win rate) with a small gap; a plain track when there are none.
struct AnalysisDonut:View {
    let tally:KifuStats.Tally
    var lineWidth:CGFloat=12
    var body:some View {
        Canvas {context,size in
            let r=min(size.width,size.height)/2-lineWidth/2,c=CGPoint(x:size.width/2,y:size.height/2),d=tally.decided
            guard d>0 else{context.stroke(AnalysisDraw.arc(c,r,from:0,to:360),with:.color(AnalysisInk.track),lineWidth:lineWidth);return}
            let gap:Double=tally.wins>0 && tally.losses>0 ? 3:0,usable=360-2*gap,win=usable*Double(tally.wins)/Double(d),start = -90+gap/2
            if tally.wins>0 {context.stroke(AnalysisDraw.arc(c,r,from:start,to:start+win),with:.color(AnalysisInk.win),lineWidth:lineWidth)}
            if tally.losses>0 {context.stroke(AnalysisDraw.arc(c,r,from:start+win+gap,to:start+usable+gap),with:.color(AnalysisInk.loss),lineWidth:lineWidth)}
        }.accessibilityHidden(true)
    }
}

/// 100% bar of wins and losses with a 50% tick; a plain track when there are no decided games.
struct AnalysisSplitBar:View {
    let tally:KifuStats.Tally
    var body:some View {
        Canvas {context,size in
            let d=tally.decided,h=size.height,y=h*0.15,bar=h*0.7
            if d==0 {context.fill(Path(roundedRect:CGRect(x:0,y:y,width:size.width,height:bar),cornerRadius:2),with:.color(AnalysisInk.track))}
            else{
                let gap:CGFloat=tally.wins>0 && tally.losses>0 ? 1.5:0,w=(size.width-gap)*CGFloat(tally.wins)/CGFloat(d)
                if tally.wins>0 {context.fill(Path(roundedRect:CGRect(x:0,y:y,width:w,height:bar),cornerRadius:2),with:.color(AnalysisInk.win))}
                if tally.losses>0 {context.fill(Path(roundedRect:CGRect(x:w+gap,y:y,width:size.width-w-gap,height:bar),cornerRadius:2),with:.color(AnalysisInk.loss))}
            }
            context.stroke(AnalysisDraw.line(CGPoint(x:size.width/2,y:0),CGPoint(x:size.width/2,y:h)),with:.color(AnalysisInk.mid),lineWidth:1)
        }.accessibilityHidden(true)
    }
}

/// Label and record on the first line; under them a 100% bar of wins and losses with a 50% tick (as on Android).
/// A tappable row shows › after the label.
struct AnalysisRateRow:View {
    let label:String
    let tally:KifuStats.Tally
    var tappable=false
    /// What VoiceOver reads before the numbers; the label when nil.
    var spoken:String?=nil
    var body:some View {
        VStack(alignment:.leading,spacing:5) {
            HStack(alignment:.firstTextBaseline,spacing:6) {
                Text(label).font(AppFonts.ui(AnalysisSize.label)).foregroundStyle(.white).lineLimit(1)
                if tappable {Text("›").font(AppFonts.ui(AnalysisSize.label,bold:true)).foregroundStyle(AnalysisInk.ink2)}
                Spacer(minLength:6)
                Text(AnalysisText.record(tally)).font(AppFonts.ui(AnalysisSize.sm)).foregroundStyle(AnalysisInk.ink2).lineLimit(1)
                Text(KifuStats.whole(tally.rate)).font(AppFonts.ui(AnalysisSize.label,bold:true)).foregroundStyle(.white).lineLimit(1)
            }
            AnalysisSplitBar(tally:tally).frame(height:14)
        }.padding(.vertical,3).contentShape(Rectangle())
        .accessibilityElement(children:.ignore).accessibilityLabel("\(spoken ?? label)：勝率\(KifuStats.percent(tally.rate))、\(AnalysisText.record(tally))")
    }
}

struct AnalysisEmptyCard:View {
    let withoutText:Int
    var body:some View {
        AnalysisCard(title:"コピーした棋譜がまだありません") {
            Text("ホームの「棋譜を貼り付け」から将棋ウォーズ・将棋倶楽部24・81道場・将棋クエスト・lishogiなどの棋譜を取り込むと、棋譜に載っている名前から自分の勝率・手数・先後を集計します。")
                .font(AppFonts.style(15,.subheadline)).foregroundStyle(AnalysisInk.ink)
            Text("アプリ内の対局は集計に含みません。").font(AppFonts.style(14,.footnote)).foregroundStyle(AnalysisInk.ink2)
            if withoutText>0 {Text("本文のない以前の記録 \(withoutText)件は分析できません").font(AppFonts.style(13,.caption)).foregroundStyle(AnalysisInk.ink2)}
        }
    }
}

// MARK: - overall record

struct AnalysisSummaryCard:View {
    let stats:KifuStats
    let accounts:[String]
    var chooseAccounts:()->Void
    var body:some View {
        AnalysisCard {
            Text(accounts.isEmpty ? "自分の名前：未設定":"自分："+accounts.joined(separator:"、"))
                .font(AppFonts.ui(AnalysisSize.label,bold:true)).foregroundStyle(accounts.isEmpty ? AnalysisInk.head:AnalysisInk.ink).lineLimit(2)
            Text(scope).font(AppFonts.ui(AnalysisSize.sm)).foregroundStyle(AnalysisInk.ink2).lineLimit(2)
            if stats.mine.isEmpty {missing}else{results}
        }
    }
    var scope:String {
        var s=KifuStats.filterLabel(stats.filter)+"・コピーした棋譜\(stats.records)局"
        if !stats.filter.isEmpty{s+="（対象\(stats.records-stats.filteredOut)局）"}
        return s+"・自分の対局\(stats.mine.count)局"
    }
    var missing:some View {
        Button(action:chooseAccounts) {
            VStack(spacing:7) {
                Text(accounts.isEmpty ? "自分のアカウント名を選んでください":"選んだ名前の対局が見つかりません").font(AppFonts.ui(19,bold:true)).foregroundStyle(.white)
                Text("ここをタップ、または上の「自分の名前」から設定").font(AppFonts.ui(AnalysisSize.body)).foregroundStyle(AnalysisInk.ink2)
                if !accounts.isEmpty {
                    Text("名前が一致しない棋譜 \(stats.unmatched)局"+(stats.bothMatched>0 ? "・先後とも一致 \(stats.bothMatched)局":"")).font(AppFonts.ui(AnalysisSize.sm)).foregroundStyle(AnalysisInk.ink2)
                }
            }.frame(maxWidth:.infinity).padding(.vertical,14).contentShape(Rectangle())
        }.buttonStyle(.plain).accessibilityIdentifier("analysis_choose_accounts")
    }
    var excluded:String {
        var parts=[String]()
        if stats.unmatched>0{parts.append("他人の棋譜 \(stats.unmatched)局")}
        if stats.bothMatched>0{parts.append("先後とも自分 \(stats.bothMatched)局")}
        if stats.duplicates>0{parts.append("重複 \(stats.duplicates)局")}
        return parts.isEmpty ? "":parts.joined(separator:"・")+"は対象外"
    }
    var streak:String {stats.streak>0 ? "\(stats.streak)連勝中":stats.streak<0 ? "\(-stats.streak)連敗中":"なし"}
    var results:some View {
        let all=stats.all,last=stats.last
        return VStack(alignment:.leading,spacing:10) {
            HStack(alignment:.center,spacing:14) {
                ZStack {
                    AnalysisDonut(tally:all,lineWidth:13).frame(width:112,height:112)
                    VStack(spacing:1) {
                        Text(KifuStats.percent(all.rate)).font(AppFonts.ui(22,bold:true)).foregroundStyle(.white).accessibilityIdentifier("analysis_rate")
                        Text("勝率").font(AppFonts.ui(AnalysisSize.xs)).foregroundStyle(AnalysisInk.ink2)
                    }
                }
                VStack(alignment:.leading,spacing:4) {
                    HStack(spacing:14) {
                        HStack(spacing:5){AnalysisSwatch(color:AnalysisInk.win);Text("\(all.wins)勝").font(AppFonts.ui(27,bold:true)).foregroundStyle(.white)}
                        HStack(spacing:5){AnalysisSwatch(color:AnalysisInk.loss);Text("\(all.losses)敗").font(AppFonts.ui(27,bold:true)).foregroundStyle(.white)}
                    }.accessibilityElement(children:.combine).accessibilityIdentifier("analysis_record")
                    Text("引分 \(all.draws)・中断/結果なし \(all.other)").font(AppFonts.ui(AnalysisSize.sm)).foregroundStyle(AnalysisInk.ink2)
                    if !excluded.isEmpty {Text(excluded).font(AppFonts.ui(AnalysisSize.xs)).foregroundStyle(AnalysisInk.ink2).lineLimit(2)}
                }
            }
            HStack(spacing:6) {
                chip("直近\(KifuStats.lastCount)局",last.decided==0 ? "―":KifuStats.percent(last.rate),last.decided==0 ? "":"\(last.wins)勝\(last.losses)敗")
                chip("いま",streak,"")
                chip("最長連勝","\(stats.longestWins)局","")
                chip("最長連敗","\(stats.longestLosses)局","")
            }
            Text("勝率＝勝ち÷(勝ち＋負け)。引分・中断・結果の記載がない棋譜は除外").font(AppFonts.ui(AnalysisSize.xs)).foregroundStyle(AnalysisInk.ink2)
        }
    }
    func chip(_ label:String,_ value:String,_ note:String)->some View {
        VStack(alignment:.leading,spacing:2) {
            Text(label).font(AppFonts.ui(AnalysisSize.xs)).foregroundStyle(AnalysisInk.ink2).lineLimit(1).minimumScaleFactor(0.8)
            Text(value).font(AppFonts.ui(18,bold:true)).foregroundStyle(.white).lineLimit(1).minimumScaleFactor(0.6)
            Text(note.isEmpty ? " ":note).font(AppFonts.ui(AnalysisSize.xs)).foregroundStyle(AnalysisInk.ink2).lineLimit(1).minimumScaleFactor(0.8)
        }.padding(.horizontal,7).padding(.vertical,7).frame(maxWidth:.infinity,alignment:.leading)
        .background(RoundedRectangle(cornerRadius:7).fill(AnalysisInk.chip))
        .accessibilityElement(children:.combine)
    }
}

/// Plain-language takeaways (KifuStats.insights, the same sentences as Android).
struct AnalysisInsightsCard:View {
    let insights:[String]
    var body:some View {
        AnalysisCard(title:"ひとことで",note:"棋譜から自動でまとめています") {
            VStack(alignment:.leading,spacing:7) {
                if insights.isEmpty {line("対局が増えると、ここに傾向をまとめます。")}
                ForEach(insights.indices,id:\.self){i in line(insights[i])}
            }.accessibilityElement(children:.combine).accessibilityIdentifier("analysis_insights")
        }
    }
    func line(_ s:String)->some View {
        HStack(alignment:.firstTextBaseline,spacing:2){Text("・");Text(s)}.font(AppFonts.ui(AnalysisSize.label)).foregroundStyle(AnalysisInk.ink)
    }
}

// MARK: - recent form

/// The last 20 results, oldest first; a square opens that game.
struct AnalysisFormCard:View {
    let stats:KifuStats
    var open:(KifuStats.Entry,Int)->Void
    var tally:KifuStats.Tally {var t=KifuStats.Tally();for m in stats.recent{t.add(m.result)};return t}
    var body:some View {
        AnalysisCard(title:"直近\(stats.recent.count)局の勝ち負け",note:AnalysisText.record(tally)) {
            HStack(spacing:2) {ForEach(0..<KifuStats.recentCount,id:\.self){i in cell(i)}}.frame(height:30)
            HStack {Text("← 古い");Spacer();Text("マスをタップでその対局");Spacer();Text("新しい →")}.font(AppFonts.ui(AnalysisSize.xs)).foregroundStyle(AnalysisInk.ink2)
        }
    }
    @ViewBuilder func cell(_ i:Int)->some View {
        if i<stats.recent.count {
            let m=stats.recent[i],g=m.entry.game
            Button{open(m.entry,m.side)}label:{
                Text(AnalysisText.glyph(m.result)).font(AppFonts.ui(AnalysisSize.xs,bold:true)).foregroundStyle(.white).minimumScaleFactor(0.7)
                    .frame(maxWidth:.infinity,maxHeight:.infinity).background(RoundedRectangle(cornerRadius:3).fill(AnalysisInk.color(m.result)))
            }.buttonStyle(.plain).accessibilityIdentifier("analysis_form")
            .accessibilityLabel(KifuStats.word(m.result)+"、"+(g.dateText.isEmpty ? "日時なし":g.dateText)+"、"+AnalysisText.name(g.player(-m.side)))
        }else{
            RoundedRectangle(cornerRadius:3).strokeBorder(AnalysisInk.track,lineWidth:0.8).frame(maxWidth:.infinity,maxHeight:.infinity)
        }
    }
}

/// Running wins minus losses: blue above the zero line (勝ち越し), orange below (負け越し).
struct AnalysisBalanceCard:View {
    let stats:KifuStats
    var now:Int {stats.balance.last ?? 0}
    var note:String? {stats.balance.isEmpty ? nil:"いま \(KifuStats.signed(now))"+(now>0 ? "（勝ち越し）":now<0 ? "（負け越し）":"（五分）")}
    var body:some View {
        let n=stats.balance.count
        AnalysisCard(title:"勝ち越し数の推移",note:note,subtitle:"勝ちで＋1、負けで−1。0の線より上は勝ち越し、下は負け越し") {
            chart.frame(height:132).accessibilityElement(children:.ignore).accessibilityLabel(note ?? "勝ち・負けが2局以上になると表示します").accessibilityIdentifier("analysis_balance")
            if n>=2 {
                HStack {
                    Text("開始"+(stats.firstDate.isEmpty ? "":" "+AnalysisText.dateOnly(stats.firstDate)))
                    Spacer()
                    Text("\(n)局目"+(stats.lastDate.isEmpty ? "":" "+AnalysisText.dateOnly(stats.lastDate)))
                }.font(AppFonts.ui(AnalysisSize.xs)).foregroundStyle(AnalysisInk.ink2).padding(.leading,34)
            }
            Text("引分・中断・結果なしは数えません").font(AppFonts.ui(AnalysisSize.xs)).foregroundStyle(AnalysisInk.ink2)
        }
    }
    var chart:some View {
        let b=stats.balance
        return Canvas {context,size in
            let plot=CGRect(x:34,y:10,width:size.width-40,height:size.height-20)
            guard b.count>=2,let high=b.max(),let low=b.min() else {
                context.draw(AnalysisDraw.label("勝ち・負けが2局以上になると表示します",AnalysisSize.body),at:CGPoint(x:plot.midX,y:plot.midY),anchor:.center);return
            }
            let lo=min(0,low),hi=max(0,high)==lo ? lo+1:max(0,high),values=[0]+b
            func y(_ v:Int)->CGFloat {plot.minY+plot.height*CGFloat(hi-v)/CGFloat(hi-lo)}
            func x(_ i:Int)->CGFloat {plot.minX+plot.width*CGFloat(i)/CGFloat(b.count)}
            let zero=y(0)
            for v in [hi,lo] where v != 0 {
                context.stroke(AnalysisDraw.line(CGPoint(x:plot.minX,y:y(v)),CGPoint(x:plot.maxX,y:y(v))),with:.color(AnalysisInk.grid),lineWidth:0.6)
                context.draw(AnalysisDraw.label(KifuStats.signed(v),11),at:CGPoint(x:plot.minX-5,y:y(v)),anchor:.trailing)
            }
            var area=Path();area.move(to:CGPoint(x:x(0),y:zero))
            for i in values.indices{area.addLine(to:CGPoint(x:x(i),y:y(values[i])))}
            area.addLine(to:CGPoint(x:x(values.count-1),y:zero));area.closeSubpath()
            var above=context;above.clip(to:Path(CGRect(x:plot.minX,y:plot.minY-2,width:plot.width,height:zero-plot.minY+2)));above.fill(area,with:.color(AnalysisInk.win.opacity(0.4)))
            var below=context;below.clip(to:Path(CGRect(x:plot.minX,y:zero,width:plot.width,height:plot.maxY-zero+2)));below.fill(area,with:.color(AnalysisInk.loss.opacity(0.4)))
            context.stroke(AnalysisDraw.line(CGPoint(x:plot.minX,y:zero),CGPoint(x:plot.maxX,y:zero)),with:.color(AnalysisInk.base),lineWidth:1)
            context.draw(AnalysisDraw.label("0",11),at:CGPoint(x:plot.minX-5,y:zero),anchor:.trailing)
            var line=Path()
            for i in values.indices{let q=CGPoint(x:x(i),y:y(values[i]));if i==0{line.move(to:q)}else{line.addLine(to:q)}}
            context.stroke(line,with:.color(AnalysisInk.ink),style:StrokeStyle(lineWidth:1.8,lineCap:.round,lineJoin:.round))
            let now=values[values.count-1],end=CGPoint(x:x(values.count-1),y:y(now)),before=y(values[values.count-2])
            context.fill(Path(ellipseIn:CGRect(x:end.x-4.5,y:end.y-4.5,width:9,height:9)),with:.color(AnalysisInk.card))
            context.fill(Path(ellipseIn:CGRect(x:end.x-3.2,y:end.y-3.2,width:6.4,height:6.4)),with:.color(now>0 ? AnalysisInk.win:now<0 ? AnalysisInk.loss:AnalysisInk.neutral))
            // The final value beside its dot, on the side the line does not come from.
            let below2=before<end.y ? end.y+20<plot.maxY+10:end.y<plot.minY+18
            context.draw(AnalysisDraw.label(KifuStats.signed(now),AnalysisSize.body,AnalysisInk.ink,bold:true),at:CGPoint(x:end.x-7,y:below2 ? end.y+5:end.y-5),anchor:below2 ? .topTrailing:.bottomTrailing)
        }
    }
}

/// Win rate of the latest 20 decided games (blue) and since the first one (dashed gray), oldest first.
struct AnalysisTrendCard:View {
    let stats:KifuStats
    var body:some View {
        let n=stats.rollingRates.count
        AnalysisCard(title:"勝率の推移（古い順）") {
            HStack(spacing:6) {
                Capsule().fill(AnalysisInk.win).frame(width:18,height:3)
                Text("直近\(KifuStats.rolling)局").font(AppFonts.ui(AnalysisSize.sm)).foregroundStyle(AnalysisInk.ink)
                dashed.frame(width:18,height:3).padding(.leading,8)
                Text("通算").font(AppFonts.ui(AnalysisSize.sm)).foregroundStyle(AnalysisInk.ink)
                Spacer()
                Text("\(n)局").font(AppFonts.ui(AnalysisSize.body)).foregroundStyle(AnalysisInk.ink2)
            }
            chart.frame(height:156).accessibilityElement(children:.ignore).accessibilityLabel(spoken).accessibilityIdentifier("analysis_trend")
            if n>=2 {
                HStack {
                    Text("1局目"+(stats.firstDate.isEmpty ? "":" "+AnalysisText.dateOnly(stats.firstDate)))
                    Spacer()
                    Text("\(n)局目"+(stats.lastDate.isEmpty ? "":" "+AnalysisText.dateOnly(stats.lastDate)))
                }.font(AppFonts.ui(AnalysisSize.xs)).foregroundStyle(AnalysisInk.ink2).padding(.leading,38)
            }
            Text("引分・中断・結果なしを除く。日時のない棋譜は保存した順").font(AppFonts.ui(AnalysisSize.xs)).foregroundStyle(AnalysisInk.ink2)
        }
    }
    var dashed:some View {
        Canvas {context,size in
            context.stroke(AnalysisDraw.line(CGPoint(x:0,y:size.height/2),CGPoint(x:size.width,y:size.height/2)),with:.color(AnalysisInk.neutral),style:StrokeStyle(lineWidth:1.6,dash:[3,2]))
        }
    }
    var spoken:String {
        guard let last=stats.rollingRates.last,let total=stats.cumulative.last else{return "勝ち・負けが2局以上になると表示します"}
        return "直近\(KifuStats.rolling)局の勝率\(KifuStats.percent(last))、通算\(KifuStats.percent(total))、\(stats.rollingRates.count)局"
    }
    var chart:some View {
        let rolling=stats.rollingRates,cumulative=stats.cumulative
        return Canvas {context,size in
            let plot=CGRect(x:38,y:10,width:size.width-46,height:size.height-20)
            for p in [0,50,100] {
                let y=plot.maxY-plot.height*CGFloat(p)/100
                context.stroke(AnalysisDraw.line(CGPoint(x:plot.minX,y:y),CGPoint(x:plot.maxX,y:y)),with:.color(p==50 ? AnalysisInk.base:AnalysisInk.grid),style:StrokeStyle(lineWidth:0.7,dash:p==50 ? [2,2]:[]))
                context.draw(AnalysisDraw.label("\(p)%",11),at:CGPoint(x:plot.minX-5,y:y),anchor:.trailing)
            }
            guard rolling.count>=2 else {
                context.draw(AnalysisDraw.label("勝ち・負けが2局以上になると表示します",AnalysisSize.body),at:CGPoint(x:plot.midX,y:plot.midY),anchor:.center)
                return
            }
            context.stroke(path(cumulative,plot),with:.color(AnalysisInk.neutral),style:StrokeStyle(lineWidth:1.6,lineCap:.round,lineJoin:.round,dash:[3,2]))
            context.stroke(path(rolling,plot),with:.color(AnalysisInk.win),style:StrokeStyle(lineWidth:2,lineCap:.round,lineJoin:.round))
            let end=point(rolling.count-1,rolling.count,rolling[rolling.count-1],plot)
            context.fill(Path(ellipseIn:CGRect(x:end.x-4.5,y:end.y-4.5,width:9,height:9)),with:.color(AnalysisInk.card))
            context.fill(Path(ellipseIn:CGRect(x:end.x-3.2,y:end.y-3.2,width:6.4,height:6.4)),with:.color(AnalysisInk.win))
            let label=AnalysisDraw.label(KifuStats.whole(rolling[rolling.count-1]),AnalysisSize.body,AnalysisInk.ink,bold:true)
            context.draw(label,at:CGPoint(x:end.x+2,y:end.y<plot.minY+18 ? end.y+6:end.y-6),anchor:end.y<plot.minY+18 ? .topTrailing:.bottomTrailing)
        }
    }
    func point(_ i:Int,_ n:Int,_ value:Double,_ plot:CGRect)->CGPoint {
        CGPoint(x:plot.minX+plot.width*CGFloat(i)/CGFloat(n-1),y:plot.maxY-plot.height*CGFloat(value))
    }
    func path(_ values:[Double],_ plot:CGRect)->Path {
        var p=Path()
        for i in values.indices {let q=point(i,values.count,values[i],plot);if i==0{p.move(to:q)}else{p.addLine(to:q)}}
        return p
    }
}

/// Games per played month as stacked columns, the month's win rate on top.
struct AnalysisMonthsCard:View {
    let stats:KifuStats
    var body:some View {
        AnalysisCard(title:"月別の成績",legend:3,subtitle:"棒の高さ＝対局数、上の数字＝その月の勝率"+(stats.undated>0 ? "（日時のない棋譜\(stats.undated)局は除く）":"")) {
            chart.frame(height:176).accessibilityElement(children:.ignore).accessibilityLabel(spoken).accessibilityIdentifier("analysis_months")
        }
    }
    var spoken:String {stats.months.map{"\($0.0) \(AnalysisText.record($0.1)) 勝率\(KifuStats.whole($0.1.rate))"}.joined(separator:"、")}
    var chart:some View {
        let months=stats.months
        return Canvas {context,size in
            let plot=CGRect(x:30,y:22,width:size.width-32,height:size.height-62)
            let top=AnalysisText.niceMax(max(1,months.map{$0.1.games}.max() ?? 1))
            AnalysisDraw.grid(context,plot,top)
            let group=plot.width/CGFloat(max(1,months.count)),w=min(30,group*0.56)
            var year=""
            for (i,m) in months.enumerated() {
                let cx=plot.minX+group*(CGFloat(i)+0.5),columnTop=AnalysisDraw.stack(context,cx-w/2,cx+w/2,plot,top,m.1)
                context.draw(AnalysisDraw.label(KifuStats.whole(m.1.rate),AnalysisSize.xs,AnalysisInk.ink,bold:true),at:CGPoint(x:cx,y:columnTop-3),anchor:.bottom)
                context.draw(AnalysisDraw.label("\(Int(m.0.suffix(2)) ?? 0)月",AnalysisSize.sm,AnalysisInk.ink),at:CGPoint(x:cx,y:plot.maxY+13),anchor:.center)
                if m.0.prefix(4) != year {year=String(m.0.prefix(4));context.draw(AnalysisDraw.label(year+"年",AnalysisSize.xs),at:CGPoint(x:cx,y:plot.maxY+31),anchor:.center)}
            }
        }
    }
}

// MARK: - how games are won and lost

struct AnalysisSidesCard:View {
    let stats:KifuStats
    var note:String {
        guard stats.sente.decided>=3,stats.gote.decided>=3,let s=stats.sente.rate,let g=stats.gote.rate else{return "どちらかの勝ち負けが3局未満のため比較しません"}
        let d=KifuStats.points(s-g)
        return abs(d)<5 ? "先手と後手の差は小さめです（5ポイント未満）":(d>0 ? "先手":"後手")+"のほうが\(KifuStats.one(abs(d)))ポイント高い"
    }
    var body:some View {
        AnalysisCard(title:"先手・後手別の勝率",legend:2,subtitle:note) {
            HStack(spacing:0) {
                side("▲ 先手",stats.sente,id:"analysis_sente")
                side("△ 後手",stats.gote,id:"analysis_gote")
            }
        }
    }
    func side(_ label:String,_ t:KifuStats.Tally,id:String)->some View {
        let record=t.games==0 ? "対局なし":AnalysisText.record(t)
        return VStack(spacing:7) {
            Text(label).font(AppFonts.ui(AnalysisSize.label+0.5,bold:true)).foregroundStyle(.white)
            ZStack {
                AnalysisDonut(tally:t,lineWidth:10).frame(width:94,height:94)
                Text(KifuStats.percent(t.rate)).font(AppFonts.ui(17,bold:true)).foregroundStyle(.white)
            }
            Text(record).font(AppFonts.ui(AnalysisSize.body)).foregroundStyle(AnalysisInk.ink)
        }.frame(maxWidth:.infinity)
        .accessibilityElement(children:.ignore).accessibilityIdentifier(id)
        .accessibilityLabel(String(label.dropFirst(2))+"：勝率"+KifuStats.percent(t.rate)+"、"+record)
    }
}

/// Losses (left) and wins (right) by the total number of moves, with the win rate of each range.
struct AnalysisMovesCard:View {
    static let row:CGFloat=26,top:CGFloat=26
    let stats:KifuStats
    var note:String {
        guard stats.all.losses>0 else{return "負けた対局はありません"}
        var most=0;for i in 1..<stats.lossBuckets.count where stats.lossBuckets[i]>stats.lossBuckets[most]{most=i}
        return "負けは\(KifuStats.bucketWords[most])が最多（\(stats.lossBuckets[most])局）。右端は手数ごとの勝率"
    }
    var body:some View {
        AnalysisCard(title:"何手で負けたか・勝ったか（総手数）",legend:2,subtitle:note) {
            chart.frame(height:CGFloat(KifuStats.buckets.count)*AnalysisMovesCard.row+AnalysisMovesCard.top).accessibilityElement(children:.ignore).accessibilityLabel(spoken).accessibilityIdentifier("analysis_moves")
            Text(summary("負け",stats.lossMoves,extreme:"最短",value:stats.lossMoves.min)).font(AppFonts.ui(AnalysisSize.body)).foregroundStyle(.white)
            Text(summary("勝ち",stats.winMoves,extreme:"最長",value:stats.winMoves.max)).font(AppFonts.ui(AnalysisSize.body)).foregroundStyle(.white)
        }
    }
    func summary(_ label:String,_ m:KifuStats.MoveSummary,extreme:String,value:Int)->String {
        "\(label) \(m.count)局："+(m.count==0 ? "―":"平均\(AnalysisText.one(m.average))手・中央値\(AnalysisText.one(m.median))手・\(extreme)\(value)手")
    }
    var spoken:String {
        KifuStats.buckets.indices.map{"\(KifuStats.buckets[$0])手 負け\(stats.lossBuckets[$0])局 勝ち\(stats.winBuckets[$0])局"}.joined(separator:"、")
    }
    var chart:some View {
        let wins=stats.winBuckets,losses=stats.lossBuckets
        return Canvas {context,size in
            let rate:CGFloat=46,width=size.width-rate,center=width/2,half:CGFloat=32,row=AnalysisMovesCard.row,top=AnalysisMovesCard.top
            let unit=(center-half-24)/CGFloat(max(1,(wins+losses).max() ?? 1))
            context.draw(AnalysisDraw.label("← 負け",AnalysisSize.sm,AnalysisInk.ink,bold:true),at:CGPoint(x:center-half-2,y:11),anchor:.trailing)
            context.draw(AnalysisDraw.label("手数",AnalysisSize.xs),at:CGPoint(x:center,y:11),anchor:.center)
            context.draw(AnalysisDraw.label("勝ち →",AnalysisSize.sm,AnalysisInk.ink,bold:true),at:CGPoint(x:center+half+2,y:11),anchor:.leading)
            context.draw(AnalysisDraw.label("勝率",AnalysisSize.xs),at:CGPoint(x:width+rate/2,y:11),anchor:.center)
            for i in KifuStats.buckets.indices {
                let y=top+CGFloat(i)*row,mid=y+row/2,lo=losses[i],wi=wins[i]
                if i%2==0 {context.fill(Path(CGRect(x:0,y:y,width:size.width,height:row)),with:.color(AnalysisInk.stripe))}
                context.draw(AnalysisDraw.label(KifuStats.buckets[i],AnalysisSize.xs,AnalysisInk.ink),at:CGPoint(x:center,y:mid),anchor:.center)
                if lo>0 {
                    let x=center-half-unit*CGFloat(lo)
                    context.fill(Path(roundedRect:CGRect(x:x,y:mid-6,width:unit*CGFloat(lo),height:12),cornerRadius:2.5),with:.color(AnalysisInk.loss))
                    context.draw(AnalysisDraw.label("\(lo)",AnalysisSize.sm,AnalysisInk.ink,bold:true),at:CGPoint(x:x-4,y:mid),anchor:.trailing)
                }
                if wi>0 {
                    let x=center+half+unit*CGFloat(wi)
                    context.fill(Path(roundedRect:CGRect(x:center+half,y:mid-6,width:unit*CGFloat(wi),height:12),cornerRadius:2.5),with:.color(AnalysisInk.win))
                    context.draw(AnalysisDraw.label("\(wi)",AnalysisSize.sm,AnalysisInk.ink,bold:true),at:CGPoint(x:x+4,y:mid),anchor:.leading)
                }
                context.draw(AnalysisDraw.label(lo+wi>0 ? KifuStats.whole(Double(wi)/Double(lo+wi)):"―",AnalysisSize.sm,AnalysisInk.ink),at:CGPoint(x:width+rate/2,y:mid),anchor:.center)
            }
        }
    }
}

struct AnalysisReasonsCard:View {
    static let maxRows=6
    let stats:KifuStats
    var body:some View {
        AnalysisCard(title:"終局の内訳") {
            section("負けた理由",stats.lossReasons,stats.all.losses,AnalysisInk.loss)
            section("勝った理由",stats.winReasons,stats.all.wins,AnalysisInk.win)
        }
    }
    /// Rows folded to at most six: the sixth becomes その他 with the rest.
    func rows(_ counts:[(String,Int)])->[(String,Int)] {
        guard counts.count>AnalysisReasonsCard.maxRows else{return counts}
        let rest=counts[(AnalysisReasonsCard.maxRows-1)...].reduce(0){$0+$1.1}
        return Array(counts.prefix(AnalysisReasonsCard.maxRows-1))+[("その他",rest)]
    }
    func section(_ title:String,_ counts:[(String,Int)],_ total:Int,_ color:Color)->some View {
        let shown=rows(counts),top=max(1,counts.first?.1 ?? 1)
        return VStack(alignment:.leading,spacing:7) {
            HStack(spacing:6){AnalysisSwatch(color:color);Text(title).font(AppFonts.ui(AnalysisSize.label,bold:true)).foregroundStyle(AnalysisInk.ink)}
            if shown.isEmpty {Text("なし").font(AppFonts.ui(AnalysisSize.body)).foregroundStyle(AnalysisInk.ink2)}
            ForEach(shown.indices,id:\.self){i in
                HStack(spacing:8) {
                    Text(shown[i].0).font(AppFonts.ui(AnalysisSize.label)).foregroundStyle(.white).lineLimit(1).minimumScaleFactor(0.8).frame(width:94,alignment:.leading)
                    GeometryReader {geo in RoundedRectangle(cornerRadius:2.5).fill(color).frame(width:max(2,geo.size.width*CGFloat(shown[i].1)/CGFloat(top)))}.frame(height:12)
                    Text("\(shown[i].1)局 \(KifuStats.share(shown[i].1,max(1,total)))%").font(AppFonts.ui(AnalysisSize.sm)).foregroundStyle(AnalysisInk.ink).frame(width:84,alignment:.trailing)
                }.accessibilityElement(children:.ignore).accessibilityLabel("\(title) \(shown[i].0) \(shown[i].1)局、\(KifuStats.share(shown[i].1,max(1,total)))%")
            }
        }.frame(maxWidth:.infinity,alignment:.leading).padding(.bottom,4)
    }
}

// MARK: - opponents, timing and openings

struct AnalysisStrengthCard:View {
    let stats:KifuStats
    var body:some View {
        AnalysisCard(title:"相手の強さ別",legend:2,subtitle:"段級・レートが両者に書かれた\(stats.compared)局（レート差\(KifuStats.ratingEqual)未満は同格）") {
            ForEach(0..<3,id:\.self){k in AnalysisRateRow(label:"\(KifuStats.strengthNames[k]) \(stats.strength[k].games)局",tally:stats.strength[k])}
        }.accessibilityElement(children:.contain).accessibilityIdentifier("analysis_strength")
    }
}

/// Games by time of day and by weekday: two charts of stacked columns on one count scale, the win rate on top.
struct AnalysisTimesCard:View {
    let stats:KifuStats
    var body:some View {
        AnalysisCard(title:"時間帯・曜日別",legend:3,subtitle:"棒の高さ＝対局数、上の数字＝勝率（開始日時の記載がある棋譜）") {
            VStack(alignment:.leading,spacing:6) {
                Text("時間帯").font(AppFonts.ui(AnalysisSize.sm,bold:true)).foregroundStyle(AnalysisInk.ink)
                chart(stats.timeBands,KifuStats.bandNames,KifuStats.bandHours).frame(height:156)
                Text("曜日").font(AppFonts.ui(AnalysisSize.sm,bold:true)).foregroundStyle(AnalysisInk.ink).padding(.top,4)
                chart(stats.weekdays,KifuStats.weekdayNames,nil).frame(height:136)
            }.accessibilityElement(children:.ignore).accessibilityLabel(spoken).accessibilityIdentifier("analysis_times")
            if stats.untimed>0 {Text("時刻のない棋譜\(stats.untimed)局は時間帯に含みません").font(AppFonts.ui(AnalysisSize.xs)).foregroundStyle(AnalysisInk.ink2)}
        }
    }
    var spoken:String {
        let bands=(0..<4).map{"\(KifuStats.bandNames[$0]) \(AnalysisText.record(stats.timeBands[$0]))"}
        let days=(0..<7).map{"\(KifuStats.weekdayNames[$0])曜 \(AnalysisText.record(stats.weekdays[$0]))"}
        return (bands+days).joined(separator:"、")
    }
    /// The scale shared by both charts.
    var top:Int {AnalysisText.niceMax(max(1,(stats.timeBands+stats.weekdays).map{$0.games}.max() ?? 1))}
    func chart(_ tallies:[KifuStats.Tally],_ names:[String],_ hours:[String]?)->some View {
        let top=self.top
        return Canvas {context,size in
            let plot=CGRect(x:30,y:22,width:size.width-32,height:size.height-(hours==nil ? 48:64))
            AnalysisDraw.grid(context,plot,top)
            let group=plot.width/CGFloat(tallies.count),w=min(hours==nil ? 26:34,group*0.5)
            for (i,t) in tallies.enumerated() {
                let cx=plot.minX+group*(CGFloat(i)+0.5),columnTop=AnalysisDraw.stack(context,cx-w/2,cx+w/2,plot,top,t)
                if t.games>0 {context.draw(AnalysisDraw.label(KifuStats.whole(t.rate),AnalysisSize.xs,AnalysisInk.ink,bold:true),at:CGPoint(x:cx,y:columnTop-3),anchor:.bottom)}
                context.draw(AnalysisDraw.label(names[i],AnalysisSize.sm,AnalysisInk.ink),at:CGPoint(x:cx,y:plot.maxY+13),anchor:.center)
                if let hours {context.draw(AnalysisDraw.label(hours[i],AnalysisSize.xs),at:CGPoint(x:cx,y:plot.maxY+31),anchor:.center)}
            }
        }
    }
}

struct AnalysisOpeningsCard:View {
    static let maxRows=8
    let stats:KifuStats
    var written:Int {stats.openings.reduce(0){$0+$1.1.games}}
    var body:some View {
        let shown=Array(stats.openings.prefix(AnalysisOpeningsCard.maxRows))
        AnalysisCard(title:"棋譜に記載の戦型",legend:2,subtitle:"戦型が書かれた棋譜\(written)局（将棋ウォーズなど）。多い順") {
            ForEach(shown.indices,id:\.self){i in AnalysisRateRow(label:"\(shown[i].0) \(shown[i].1.games)局",tally:shown[i].1)}
            if stats.openings.count>AnalysisOpeningsCard.maxRows {
                Text("ほか\(stats.openings.count-AnalysisOpeningsCard.maxRows)種類").font(AppFonts.ui(AnalysisSize.sm)).foregroundStyle(AnalysisInk.ink2)
            }
        }.accessibilityElement(children:.contain).accessibilityIdentifier("analysis_openings")
    }
}

/// Win rates by a 戦型 judged from the moves (formation, the user's or the opponent's strategy, 相居飛車 kind); a row
/// narrows the page to it, as on Android.
struct AnalysisStyleCard:View {
    let title:String
    let note:String
    let names:[String]
    let tallies:[KifuStats.Tally]
    let prefix:String
    let id:String
    var select:(String)->Void
    var body:some View {
        AnalysisCard(title:title,legend:2,subtitle:note) {
            ForEach(names.indices.filter{tallies[$0].games>0},id:\.self){k in
                Button{select(prefix+names[k])}label:{
                    AnalysisRateRow(label:"\(names[k]) \(tallies[k].games)局",tally:tallies[k],tappable:true,spoken:"\(title) \(names[k]) \(tallies[k].games)局")
                }.buttonStyle(.plain).accessibilityIdentifier("analysis_style")
            }
        }.accessibilityElement(children:.contain).accessibilityIdentifier(id)
    }
}

/// Results per event (棋戦); tapping a row narrows the page to that event.
struct AnalysisGroupsCard:View {
    static let maxRows=12
    let stats:KifuStats
    var select:(String)->Void
    var body:some View {
        let shown=Array(stats.groups.prefix(AnalysisGroupsCard.maxRows))
        AnalysisCard(title:"棋戦別",legend:2,subtitle:"行をタップすると、その棋戦だけで集計します") {
            ForEach(shown.indices,id:\.self){i in
                Button{select(shown[i].0)}label:{AnalysisRateRow(label:shown[i].0,tally:shown[i].1,tappable:true)}.buttonStyle(.plain).accessibilityIdentifier("analysis_group")
            }
            if stats.groups.count>AnalysisGroupsCard.maxRows {
                Text("ほか\(stats.groups.count-AnalysisGroupsCard.maxRows)件は「絞り込み」から選べます").font(AppFonts.ui(AnalysisSize.sm)).foregroundStyle(AnalysisInk.ink2)
            }
        }
    }
}

// MARK: - list

/// The copied records of the filter, newest first; a row opens the details.
struct AnalysisListCard:View {
    let stats:KifuStats
    let accounts:[String]
    var open:(KifuStats.Entry,Int)->Void
    var body:some View {
        AnalysisCard(title:"コピーした棋譜（新しい順）",note:"タップで詳細・検討") {
            if stats.listed.isEmpty {Text("この条件の棋譜はありません").font(AppFonts.ui(AnalysisSize.body)).foregroundStyle(AnalysisInk.ink2).frame(maxWidth:.infinity).padding(.vertical,8)}
            LazyVStack(spacing:0) {
                ForEach(stats.listed,id:\.id){e in
                    let side=KifuStats.side(e.game,accounts)
                    Button{open(e,side)}label:{AnalysisRow(entry:e,side:side)}.buttonStyle(.plain).accessibilityIdentifier("analysis_row")
                }
            }
        }
    }
}

struct AnalysisRow:View {
    let entry:KifuStats.Entry
    let side:Int
    var mine:Bool {side==1 || side == -1}
    var result:KifuStats.Result? {mine ? KifuStats.Mine(entry,side:side).result:nil}
    var badge:String {
        switch result {case .win?:return "勝";case .loss?:return "負";case .draw?:return "分";case .other?:return "他";case nil:return "―"}
    }
    var color:Color {
        switch result {case .win?:return AnalysisInk.win;case .loss?:return AnalysisInk.loss;case .draw?,.other?:return AnalysisInk.neutral;case nil:return AnalysisInk.none}
    }
    var players:String {
        let g=entry.game
        if !mine {return "▲"+AnalysisText.name(g.black)+"  △"+AnalysisText.name(g.white)}
        let me=side==1 ? "▲先手":"△後手"
        return me+"（自分） vs "+AnalysisText.name(g.player(-side))
    }
    var when:String {entry.game.dateText.isEmpty ? "日時なし":entry.game.dateText}
    var ending:String {entry.game.outcome == .unknown ? "結果なし":entry.game.reason}
    var spoken:String {
        var parts=[String]()
        if let result{parts.append(KifuStats.word(result))}
        parts+=[players,"\(entry.game.moves)手",ending,when,AnalysisText.styleLabel(entry,side)]
        return parts.joined(separator:"、")
    }
    var body:some View {
        VStack(spacing:0) {
            Rectangle().fill(AnalysisInk.rule).frame(height:0.5)
            HStack(spacing:10) {
                Text(badge).font(AppFonts.ui(17,bold:true)).foregroundStyle(.white).frame(width:36,height:36).background(RoundedRectangle(cornerRadius:5).fill(color))
                VStack(alignment:.leading,spacing:3) {
                    Text(when+"  "+entry.game.group).font(AppFonts.ui(AnalysisSize.xs)).foregroundStyle(AnalysisInk.ink2).lineLimit(1)
                    Text(players).font(AppFonts.ui(AnalysisSize.label,bold:true)).foregroundStyle(.white).lineLimit(1)
                    Text(AnalysisText.styleLabel(entry,side)).font(AppFonts.ui(AnalysisSize.xs)).foregroundStyle(AnalysisInk.ink2).lineLimit(1)
                }
                Spacer(minLength:6)
                VStack(alignment:.trailing,spacing:4) {
                    Text("\(entry.game.moves)手").font(AppFonts.ui(AnalysisSize.body,bold:true)).foregroundStyle(.white)
                    Text(ending).font(AppFonts.ui(AnalysisSize.sm)).foregroundStyle(AnalysisInk.ink2).lineLimit(1)
                }
            }.padding(.vertical,9)
        }.contentShape(Rectangle())
        .accessibilityElement(children:.ignore).accessibilityLabel(spoken)
    }
}

/// Picks the user's account names: the names written in the records (most frequent first) and any typed by hand.
struct AnalysisAccountsView:View {
    let candidates:[(String,Int)]
    var onSave:([String])->Void
    @Environment(\.dismiss) private var dismiss
    @State private var checked:Set<String>
    @State private var manual:String
    init(candidates all:[(String,Int)],accounts:[String],onSave:@escaping ([String])->Void) {
        let shown=Array(all.prefix(60)),names=shown.map{$0.0}
        candidates=shown;self.onSave=onSave
        _checked=State(initialValue:Set(names.filter{name in accounts.contains{KifuMeta.sameAccount(name,$0)}}))
        _manual=State(initialValue:accounts.filter{account in !names.contains{KifuMeta.sameAccount($0,account)}}.joined(separator:", "))
    }
    var body:some View {
        NavigationStack {
            Form {
                Section {
                    Text("棋譜の先手・後手欄に載っている自分のアカウント名を選んでください。複数サイトのアカウントを同時に選べます。段位・レーティングの表記、全角/半角、大文字/小文字は区別せずに照合します。").font(AppFonts.style(14,.footnote))
                }
                if !candidates.isEmpty {
                    Section("棋譜に載っている名前（多い順）") {
                        ForEach(candidates.indices,id:\.self){i in
                            Toggle(candidates[i].0+"（\(candidates[i].1)局）",isOn:binding(candidates[i].0)).accessibilityIdentifier("account_"+candidates[i].0)
                        }
                    }
                }
                Section("一覧にない名前を直接入力") {
                    TextField("ほかの名前（カンマ・改行区切り）",text:$manual,axis:.vertical)
                        .textInputAutocapitalization(.never).autocorrectionDisabled().accessibilityIdentifier("account_manual")
                }
            }
            .navigationTitle("自分のアカウント名").navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement:.cancellationAction){Button("キャンセル"){dismiss()}.accessibilityIdentifier("account_cancel")}
                ToolbarItem(placement:.confirmationAction){Button("保存"){onSave(chosen);dismiss()}.accessibilityIdentifier("account_save")}
            }
        }
    }
    func binding(_ name:String)->Binding<Bool> {Binding(get:{checked.contains(name)},set:{if $0{checked.insert(name)}else{checked.remove(name)}})}
    var chosen:[String] {
        var out=candidates.map{$0.0}.filter{checked.contains($0)}
        for name in AnalysisSettings.split(manual) where !out.contains(name){out.append(name)}
        return out
    }
}
