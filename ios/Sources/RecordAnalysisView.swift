import SwiftUI

/// 成績分析: the copied records of the archive analysed by the player names written in them, as on Android
/// (RecordAnalysisActivity / AnalysisView). The user picks their account names (several services at once); the
/// page shows win rate, sente/gote, the number of moves of losses and wins, how games ended, the trend and
/// per-event results, and lists the records. A record opens in the study mode through `onOpen`.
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
    @State private var editingAccounts=false
    @State private var choosingFilter=false
    @State private var detail:AnalysisDetail?
    @State private var scrollTick=0

    var body:some View {
        NavigationStack {
            ScrollViewReader {proxy in
                ScrollView {page.padding(.horizontal,12).padding(.bottom,28).frame(maxWidth:650).frame(maxWidth:.infinity)}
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

    @ViewBuilder var page:some View {
        VStack(alignment:.leading,spacing:10) {
            Text(statusLine).font(AppFonts.style(13,.footnote)).foregroundStyle(AnalysisInk.ink2).padding(.top,10)
                .id("analysis_top").accessibilityIdentifier("record_analysis_status")
            if !loaded {
                ProgressView().tint(AnalysisInk.ink).frame(maxWidth:.infinity).padding(40)
            }else if stats.records==0 {
                AnalysisEmptyCard(withoutText:withoutText)
            }else{
                AnalysisSummaryCard(stats:stats,accounts:accounts){editingAccounts=true}
                if !stats.mine.isEmpty {
                    AnalysisSidesCard(stats:stats)
                    AnalysisMovesCard(stats:stats)
                    AnalysisReasonsCard(stats:stats)
                    AnalysisTrendCard(stats:stats)
                    AnalysisGroupsCard(stats:stats){setFilter("event:"+$0)}
                }
                AnalysisListCard(stats:stats,accounts:accounts){entry,side in detail=AnalysisDetail(entry:entry,side:side)}
            }
        }
    }
    var statusLine:String {
        !loaded ? "棋譜を読み込み中…":stats.records==0 ? "コピーした棋譜がまだありません":"コピーした棋譜 \(stats.records)局から集計（アプリ内の対局は含みません）"
    }
    @ViewBuilder var filterButtons:some View {
        ForEach(filterOptions,id:\.value){option in Button(option.label){setFilter(option.value)}}
        Button("閉じる",role:.cancel){}
    }
    /// すべての棋譜, then every site and every event of the copied records with their number of games.
    var filterOptions:[AnalysisFilterOption] {
        var sites=[(String,Int)](),events=[(String,Int)]()
        func add(_ list:inout [(String,Int)],_ key:String){if let i=list.firstIndex(where:{$0.0==key}){list[i].1+=1}else{list.append((key,1))}}
        for e in KifuStats.unique(entries).entries {add(&sites,KifuStats.site(e.game));add(&events,e.game.group)}
        var options=[AnalysisFilterOption(label:"すべての棋譜",value:"")]
        options+=sites.map{AnalysisFilterOption(label:"サイト：\($0.0)（\($0.1)局）",value:"site:"+$0.0)}
        options+=events.map{AnalysisFilterOption(label:"棋戦：\($0.0)（\($0.1)局）",value:"event:"+$0.0)}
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
    func recompute(){stats=KifuStats(entries,accounts:accounts,filter:filter)}
    func setAccounts(_ chosen:[String]){accounts=chosen;AnalysisSettings.save(accounts:accounts,filter:filter);recompute();scrollTick+=1}
    func setFilter(_ value:String){filter=value;AnalysisSettings.save(accounts:accounts,filter:filter);recompute();scrollTick+=1}
}

struct AnalysisDetail {let entry:KifuStats.Entry,side:Int}
struct AnalysisFilterOption {let label:String,value:String}

/// Colors of the analysis page, shared with Android's AnalysisView (checked for color-vision deficiency and contrast
/// on the card color): win blue, loss orange, neutral gray for draws and records without a result.
enum AnalysisInk {
    static let win=rgb(0x338ced),loss=rgb(0xe76624),neutral=rgb(0x8f8a84),track=rgb(0x4a3c36),card=rgb(0x241815)
    static let grid=rgb(0x47362f),base=rgb(0xa99c90),ink=rgb(0xf6f1ea),ink2=rgb(0xcac4bb),head=rgb(0xffe3ae)
    static let page=rgb(0x400e12),edge=rgb(0xd8b46a).opacity(0.4),rule=rgb(0x4a3a32),none=rgb(0x3d302a),mid=rgb(0xe9e2d6)
    static func rgb(_ v:UInt32)->Color {Color(red:Double((v>>16)&255)/255,green:Double((v>>8)&255)/255,blue:Double(v&255)/255)}
}

/// Texts shared by the cards.
enum AnalysisText {
    static func record(_ t:KifuStats.Tally)->String {"\(t.wins)勝\(t.losses)敗"+(t.draws+t.other>0 ? "他\(t.draws+t.other)":"")}
    static func one(_ x:Double)->String {abs(x-x.rounded())<1e-9 ? String(Int(x.rounded())):String(format:"%.1f",x)}
    static func dateOnly(_ s:String)->String {s.split(separator:" ").first.map(String.init) ?? s}
    static func name(_ s:String)->String {s.isEmpty ? "（名前なし）":s}
    /// Top of the move-count axis: a round number at or above the largest bucket.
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
        if !g.opening.isEmpty{lines.append("戦型："+g.opening)}
        return lines.joined(separator:"\n")
    }
}

/// Rounded dark card with a gold hairline and an optional title.
struct AnalysisCard<Content:View>:View {
    var title:String?=nil
    var note:String?=nil
    @ViewBuilder var content:Content
    var body:some View {
        VStack(alignment:.leading,spacing:9) {
            if title != nil || note != nil {
                HStack(alignment:.firstTextBaseline) {
                    if let title{Text(title).font(AppFonts.ui(15,bold:true)).foregroundStyle(AnalysisInk.head)}
                    Spacer(minLength:8)
                    if let note{Text(note).font(AppFonts.ui(10)).foregroundStyle(AnalysisInk.ink2)}
                }
            }
            content
        }
        .padding(14).frame(maxWidth:.infinity,alignment:.leading)
        .background(RoundedRectangle(cornerRadius:12).fill(AnalysisInk.card))
        .overlay(RoundedRectangle(cornerRadius:12).strokeBorder(AnalysisInk.edge,lineWidth:0.8))
    }
}

struct AnalysisSwatch:View {
    let color:Color
    var body:some View {RoundedRectangle(cornerRadius:1.5).fill(color).frame(width:9,height:9)}
}

/// Thin win-rate bar on a track; `midline` marks 50%.
struct AnalysisRateBar:View {
    let rate:Double?
    var midline=false
    var body:some View {
        GeometryReader {geo in
            ZStack(alignment:.leading) {
                RoundedRectangle(cornerRadius:2).fill(AnalysisInk.track)
                if let rate,rate>0 {RoundedRectangle(cornerRadius:2).fill(AnalysisInk.win).frame(width:geo.size.width*CGFloat(rate))}
                if midline {Rectangle().fill(AnalysisInk.mid).frame(width:1,height:geo.size.height+6).offset(x:geo.size.width/2-0.5)}
            }
        }
    }
}

struct AnalysisEmptyCard:View {
    let withoutText:Int
    var body:some View {
        AnalysisCard(title:"コピーした棋譜がまだありません") {
            Text("ホームの「棋譜を貼り付け」から将棋ウォーズ・将棋倶楽部24・81道場・将棋クエスト・lishogiなどの棋譜を取り込むと、棋譜に載っている名前から自分の勝率・手数・先後を集計します。")
                .font(AppFonts.style(14,.subheadline)).foregroundStyle(AnalysisInk.ink)
            Text("アプリ内の対局は集計に含みません。").font(AppFonts.style(13,.footnote)).foregroundStyle(AnalysisInk.ink2)
            if withoutText>0 {Text("本文のない以前の記録 \(withoutText)件は分析できません").font(AppFonts.style(12,.caption)).foregroundStyle(AnalysisInk.ink2)}
        }
    }
}

struct AnalysisSummaryCard:View {
    let stats:KifuStats
    let accounts:[String]
    var chooseAccounts:()->Void
    var body:some View {
        AnalysisCard {
            Text(accounts.isEmpty ? "自分の名前：未設定":"自分："+accounts.joined(separator:"、"))
                .font(AppFonts.ui(13,bold:true)).foregroundStyle(accounts.isEmpty ? AnalysisInk.head:AnalysisInk.ink).lineLimit(2)
            Text(scope).font(AppFonts.ui(11)).foregroundStyle(AnalysisInk.ink2).lineLimit(2)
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
                Text(accounts.isEmpty ? "自分のアカウント名を選んでください":"選んだ名前の対局が見つかりません").font(AppFonts.ui(17,bold:true)).foregroundStyle(.white)
                Text("ここをタップ、または上の「自分の名前」から設定").font(AppFonts.ui(12)).foregroundStyle(AnalysisInk.ink2)
                if !accounts.isEmpty {
                    Text("名前が一致しない棋譜 \(stats.unmatched)局"+(stats.bothMatched>0 ? "・先後とも一致 \(stats.bothMatched)局":"")).font(AppFonts.ui(11)).foregroundStyle(AnalysisInk.ink2)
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
    var results:some View {
        let all=stats.all
        return VStack(alignment:.leading,spacing:8) {
            HStack(alignment:.bottom,spacing:12) {
                VStack(alignment:.leading,spacing:0) {
                    Text("勝率").font(AppFonts.ui(12)).foregroundStyle(AnalysisInk.ink2)
                    Text(KifuStats.percent(all.rate)).font(AppFonts.ui(40,bold:true)).foregroundStyle(.white).accessibilityIdentifier("analysis_rate")
                }
                Spacer(minLength:4)
                VStack(alignment:.leading,spacing:4) {
                    HStack(spacing:14) {
                        HStack(spacing:5){AnalysisSwatch(color:AnalysisInk.win);Text("\(all.wins)勝").font(AppFonts.ui(19,bold:true)).foregroundStyle(.white)}
                        HStack(spacing:5){AnalysisSwatch(color:AnalysisInk.loss);Text("\(all.losses)敗").font(AppFonts.ui(19,bold:true)).foregroundStyle(.white)}
                    }.accessibilityElement(children:.combine).accessibilityIdentifier("analysis_record")
                    Text("引分 \(all.draws)・中断/結果なし \(all.other)").font(AppFonts.ui(11)).foregroundStyle(AnalysisInk.ink2)
                    if !excluded.isEmpty {Text(excluded).font(AppFonts.ui(10)).foregroundStyle(AnalysisInk.ink2).lineLimit(2)}
                }
            }
            AnalysisSegments(parts:[(all.wins,AnalysisInk.win),(all.losses,AnalysisInk.loss),(all.draws+all.other,AnalysisInk.neutral)]).frame(height:9)
            Text("勝率＝勝ち÷(勝ち＋負け)。引分・中断・結果の記載がない棋譜は除外").font(AppFonts.ui(10)).foregroundStyle(AnalysisInk.ink2)
        }
    }
}

/// Thin segmented bar: wins | losses | draws and others, with a 2-point gap between parts.
struct AnalysisSegments:View {
    let parts:[(Int,Color)]
    var body:some View {
        let shown=parts.filter{$0.0>0},total=shown.reduce(0){$0+$1.0}
        GeometryReader {geo in
            let usable=max(0,geo.size.width-CGFloat(max(0,shown.count-1))*2)
            HStack(spacing:2) {
                ForEach(shown.indices,id:\.self){i in
                    RoundedRectangle(cornerRadius:2).fill(shown[i].1).frame(width:total==0 ? 0:usable*CGFloat(shown[i].0)/CGFloat(total))
                }
            }
        }.accessibilityHidden(true)
    }
}

struct AnalysisSidesCard:View {
    let stats:KifuStats
    var body:some View {
        AnalysisCard(title:"先手・後手別の勝率",note:"線＝50%") {
            meter("▲ 先手",stats.sente,id:"analysis_sente")
            meter("△ 後手",stats.gote,id:"analysis_gote")
        }
    }
    func meter(_ label:String,_ t:KifuStats.Tally,id:String)->some View {
        let record=t.games==0 ? "対局なし":AnalysisText.record(t)
        let spoken=String(label.dropFirst(2))+"：勝率"+KifuStats.percent(t.rate)+"、"+record
        return HStack(spacing:8) {
            Text(label).font(AppFonts.ui(13,bold:true)).foregroundStyle(.white).frame(width:58,alignment:.leading)
            AnalysisRateBar(rate:t.rate,midline:true).frame(height:11)
            Text(KifuStats.percent(t.rate)).font(AppFonts.ui(13,bold:true)).foregroundStyle(.white).frame(width:52,alignment:.leading)
            Text(record).font(AppFonts.ui(11)).foregroundStyle(AnalysisInk.ink2).frame(width:72,alignment:.trailing)
        }.padding(.vertical,3)
        .accessibilityElement(children:.ignore).accessibilityIdentifier(id)
        .accessibilityLabel(spoken)
    }
}

/// Grouped columns of wins and losses by the total number of moves.
struct AnalysisMovesCard:View {
    let stats:KifuStats
    var body:some View {
        AnalysisCard(title:"何手で負けたか・勝ったか（総手数）") {
            HStack(spacing:12) {
                Spacer()
                HStack(spacing:4){AnalysisSwatch(color:AnalysisInk.win);Text("勝ち").font(AppFonts.ui(11)).foregroundStyle(AnalysisInk.ink)}
                HStack(spacing:4){AnalysisSwatch(color:AnalysisInk.loss);Text("負け").font(AppFonts.ui(11)).foregroundStyle(AnalysisInk.ink)}
            }
            chart.frame(height:170).accessibilityElement(children:.ignore).accessibilityLabel(spoken).accessibilityIdentifier("analysis_moves")
            Text(summary("負け",stats.lossMoves,extreme:"最短",value:stats.lossMoves.min)).font(AppFonts.ui(12)).foregroundStyle(.white)
            Text(summary("勝ち",stats.winMoves,extreme:"最長",value:stats.winMoves.max)).font(AppFonts.ui(12)).foregroundStyle(.white)
        }
    }
    func summary(_ label:String,_ m:KifuStats.MoveSummary,extreme:String,value:Int)->String {
        "\(label) \(m.count)局："+(m.count==0 ? "―":"平均\(AnalysisText.one(m.average))手・中央値\(AnalysisText.one(m.median))手・\(extreme)\(value)手")
    }
    var spoken:String {
        KifuStats.buckets.indices.map{"\(KifuStats.buckets[$0])手 勝ち\(stats.winBuckets[$0])局 負け\(stats.lossBuckets[$0])局"}.joined(separator:"、")
    }
    var chart:some View {
        let wins=stats.winBuckets,losses=stats.lossBuckets
        let top=AnalysisText.niceMax(max(1,(wins+losses).max() ?? 1))
        return Canvas {context,size in
            let plot=CGRect(x:26,y:12,width:size.width-30,height:size.height-40)
            for i in 0...4 {
                let y=plot.maxY-plot.height*CGFloat(i)/4
                var line=Path();line.move(to:CGPoint(x:plot.minX,y:y));line.addLine(to:CGPoint(x:plot.maxX,y:y))
                context.stroke(line,with:.color(i==0 ? AnalysisInk.base:AnalysisInk.grid),lineWidth:i==0 ? 1:0.6)
                if i%2==0 && top*i%4==0 {context.draw(label("\(top*i/4)",9),at:CGPoint(x:plot.minX-4,y:y),anchor:.trailing)}
            }
            let n=KifuStats.buckets.count,group=plot.width/CGFloat(n),width=min(16,group/2-3)
            for i in 0..<n {
                let center=plot.minX+group*(CGFloat(i)+0.5)
                column(context,from:center-width-1,to:center-1,plot:plot,count:wins[i],top:top,color:AnalysisInk.win)
                column(context,from:center+1,to:center+width+1,plot:plot,count:losses[i],top:top,color:AnalysisInk.loss)
                context.draw(label(KifuStats.buckets[i],8.5),at:CGPoint(x:center,y:plot.maxY+10),anchor:.center)
            }
            context.draw(label("手",8.5),at:CGPoint(x:plot.maxX,y:plot.maxY+23),anchor:.trailing)
        }
    }
    func label(_ s:String,_ size:CGFloat,_ color:Color=AnalysisInk.ink2)->Text {Text(s).font(AppFonts.ui(size)).foregroundColor(color)}
    /// A column with rounded data end and square base, its count above it.
    func column(_ context:GraphicsContext,from x0:CGFloat,to x1:CGFloat,plot:CGRect,count:Int,top:Int,color:Color) {
        guard count>0 else{return}
        let height=plot.height*CGFloat(count)/CGFloat(top),y0=plot.maxY-height
        context.fill(Path(roundedRect:CGRect(x:x0,y:y0,width:x1-x0,height:height),cornerRadius:2),with:.color(color))
        context.fill(Path(CGRect(x:x0,y:max(y0,plot.maxY-2),width:x1-x0,height:min(2,height))),with:.color(color))
        context.draw(label("\(count)",8.5,AnalysisInk.ink),at:CGPoint(x:(x0+x1)/2,y:y0-2),anchor:.bottom)
    }
}

struct AnalysisReasonsCard:View {
    static let maxRows=6
    let stats:KifuStats
    var body:some View {
        AnalysisCard(title:"終局の内訳") {
            HStack(alignment:.top,spacing:16) {
                column("負けた理由",stats.lossReasons,AnalysisInk.loss)
                column("勝った理由",stats.winReasons,AnalysisInk.win)
            }
        }
    }
    /// Rows folded to at most six: the sixth becomes その他 with the rest.
    func rows(_ counts:[(String,Int)])->[(String,Int)] {
        guard counts.count>AnalysisReasonsCard.maxRows else{return counts}
        let rest=counts[(AnalysisReasonsCard.maxRows-1)...].reduce(0){$0+$1.1}
        return Array(counts.prefix(AnalysisReasonsCard.maxRows-1))+[("その他",rest)]
    }
    func column(_ title:String,_ counts:[(String,Int)],_ color:Color)->some View {
        let shown=rows(counts),top=max(1,counts.first?.1 ?? 1)
        return VStack(alignment:.leading,spacing:6) {
            HStack(spacing:5){Text(title).font(AppFonts.ui(12,bold:true)).foregroundStyle(AnalysisInk.ink);AnalysisSwatch(color:color)}
            if shown.isEmpty {Text("なし").font(AppFonts.ui(12)).foregroundStyle(AnalysisInk.ink2)}
            ForEach(shown.indices,id:\.self){i in
                HStack(spacing:6) {
                    Text(shown[i].0).font(AppFonts.ui(12)).foregroundStyle(.white).lineLimit(1).frame(width:58,alignment:.leading)
                    GeometryReader {geo in RoundedRectangle(cornerRadius:2).fill(color).frame(width:max(2,geo.size.width*CGFloat(shown[i].1)/CGFloat(top)))}.frame(height:9)
                    Text("\(shown[i].1)").font(AppFonts.ui(12)).foregroundStyle(AnalysisInk.ink).frame(width:24,alignment:.trailing)
                }.accessibilityElement(children:.ignore).accessibilityLabel("\(title) \(shown[i].0) \(shown[i].1)局")
            }
        }.frame(maxWidth:.infinity,alignment:.leading)
    }
}

/// Win rate of the latest 20 decided games (blue) and since the first one (dashed gray), oldest first.
struct AnalysisTrendCard:View {
    let stats:KifuStats
    var body:some View {
        let n=stats.rollingRates.count
        AnalysisCard(title:"勝率の推移（古い順）") {
            HStack(spacing:6) {
                Capsule().fill(AnalysisInk.win).frame(width:16,height:2.5)
                Text("直近\(KifuStats.rolling)局").font(AppFonts.ui(11)).foregroundStyle(AnalysisInk.ink)
                dashed.frame(width:16,height:2.5).padding(.leading,8)
                Text("通算").font(AppFonts.ui(11)).foregroundStyle(AnalysisInk.ink)
                Spacer()
                Text("\(n)局").font(AppFonts.ui(11)).foregroundStyle(AnalysisInk.ink2)
            }
            chart.frame(height:150).accessibilityElement(children:.ignore).accessibilityLabel(spoken).accessibilityIdentifier("analysis_trend")
            if n>=2 {
                HStack {
                    Text("1局目"+(stats.firstDate.isEmpty ? "":" "+AnalysisText.dateOnly(stats.firstDate)))
                    Spacer()
                    Text("\(n)局目"+(stats.lastDate.isEmpty ? "":" "+AnalysisText.dateOnly(stats.lastDate)))
                }.font(AppFonts.ui(10)).foregroundStyle(AnalysisInk.ink2).padding(.leading,30)
            }
            Text("引分・中断・結果なしを除く。日時のない棋譜は保存した日時の順").font(AppFonts.ui(10)).foregroundStyle(AnalysisInk.ink2)
        }
    }
    var dashed:some View {
        Canvas {context,size in
            var line=Path();line.move(to:CGPoint(x:0,y:size.height/2));line.addLine(to:CGPoint(x:size.width,y:size.height/2))
            context.stroke(line,with:.color(AnalysisInk.neutral),style:StrokeStyle(lineWidth:1.6,dash:[3,2]))
        }
    }
    var spoken:String {
        guard let last=stats.rollingRates.last,let total=stats.cumulative.last else{return "勝ち・負けが2局以上になると表示します"}
        return "直近\(KifuStats.rolling)局の勝率\(KifuStats.percent(last))、通算\(KifuStats.percent(total))、\(stats.rollingRates.count)局"
    }
    var chart:some View {
        let rolling=stats.rollingRates,cumulative=stats.cumulative
        return Canvas {context,size in
            let plot=CGRect(x:30,y:8,width:size.width-40,height:size.height-16)
            for p in [0,50,100] {
                let y=plot.maxY-plot.height*CGFloat(p)/100
                var line=Path();line.move(to:CGPoint(x:plot.minX,y:y));line.addLine(to:CGPoint(x:plot.maxX,y:y))
                context.stroke(line,with:.color(p==50 ? AnalysisInk.base:AnalysisInk.grid),style:StrokeStyle(lineWidth:0.7,dash:p==50 ? [2,2]:[]))
                context.draw(Text(verbatim:"\(p)%").font(AppFonts.ui(9)).foregroundColor(AnalysisInk.ink2),at:CGPoint(x:plot.minX-4,y:y),anchor:.trailing)
            }
            guard rolling.count>=2 else {
                context.draw(Text("勝ち・負けが2局以上になると表示します").font(AppFonts.ui(12)).foregroundColor(AnalysisInk.ink2),at:CGPoint(x:plot.midX,y:plot.midY),anchor:.center)
                return
            }
            context.stroke(path(cumulative,plot),with:.color(AnalysisInk.neutral),style:StrokeStyle(lineWidth:1.6,lineCap:.round,lineJoin:.round,dash:[3,2]))
            context.stroke(path(rolling,plot),with:.color(AnalysisInk.win),style:StrokeStyle(lineWidth:2,lineCap:.round,lineJoin:.round))
            let end=point(rolling.count-1,rolling.count,rolling[rolling.count-1],plot)
            context.fill(Path(ellipseIn:CGRect(x:end.x-4.5,y:end.y-4.5,width:9,height:9)),with:.color(AnalysisInk.card))
            context.fill(Path(ellipseIn:CGRect(x:end.x-3.2,y:end.y-3.2,width:6.4,height:6.4)),with:.color(AnalysisInk.win))
            let label=Text(verbatim:"\(Int((rolling[rolling.count-1]*100).rounded()))%").font(AppFonts.ui(10,bold:true)).foregroundColor(AnalysisInk.ink)
            context.draw(label,at:CGPoint(x:end.x+2,y:end.y<plot.minY+14 ? end.y+6:end.y-6),anchor:end.y<plot.minY+14 ? .topTrailing:.bottomTrailing)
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

/// Results per event (棋戦); tapping a row narrows the page to that event.
struct AnalysisGroupsCard:View {
    static let maxRows=12
    let stats:KifuStats
    var select:(String)->Void
    var body:some View {
        let shown=Array(stats.groups.prefix(AnalysisGroupsCard.maxRows))
        AnalysisCard(title:"棋戦別",note:"タップで絞り込み") {
            ForEach(shown.indices,id:\.self){i in
                Button{select(shown[i].0)}label:{row(shown[i].0,shown[i].1)}.buttonStyle(.plain).accessibilityIdentifier("analysis_group")
            }
            if stats.groups.count>AnalysisGroupsCard.maxRows {
                Text("ほか\(stats.groups.count-AnalysisGroupsCard.maxRows)件は「絞り込み」から選べます").font(AppFonts.ui(11)).foregroundStyle(AnalysisInk.ink2)
            }
        }
    }
    func row(_ name:String,_ t:KifuStats.Tally)->some View {
        HStack(spacing:8) {
            Text(name).font(AppFonts.ui(12)).foregroundStyle(.white).lineLimit(1).frame(maxWidth:.infinity,alignment:.leading)
            AnalysisRateBar(rate:t.rate).frame(width:80,height:9)
            Text(KifuStats.percent(t.rate)).font(AppFonts.ui(12,bold:true)).foregroundStyle(.white).frame(width:48,alignment:.leading)
            Text(AnalysisText.record(t)).font(AppFonts.ui(11)).foregroundStyle(AnalysisInk.ink2).frame(width:66,alignment:.trailing)
        }.padding(.vertical,4).contentShape(Rectangle())
        .accessibilityElement(children:.ignore).accessibilityLabel("\(name)：勝率\(KifuStats.percent(t.rate))、\(AnalysisText.record(t))")
    }
}

/// The copied records of the filter, newest first; a row opens the details.
struct AnalysisListCard:View {
    let stats:KifuStats
    let accounts:[String]
    var open:(KifuStats.Entry,Int)->Void
    var body:some View {
        AnalysisCard(title:"コピーした棋譜（新しい順）",note:"タップで詳細・検討") {
            if stats.listed.isEmpty {Text("この条件の棋譜はありません").font(AppFonts.ui(12)).foregroundStyle(AnalysisInk.ink2).frame(maxWidth:.infinity).padding(.vertical,8)}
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
        switch result {case .win?:return "勝";case .loss?:return "負";case .draw?:return "分";case .other?:return "？";case nil:return "―"}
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
        parts+=[players,"\(entry.game.moves)手",ending,when]
        return parts.joined(separator:"、")
    }
    var body:some View {
        VStack(spacing:0) {
            Rectangle().fill(AnalysisInk.rule).frame(height:0.5)
            HStack(spacing:10) {
                Text(badge).font(AppFonts.ui(15,bold:true)).foregroundStyle(.white).frame(width:30,height:30).background(RoundedRectangle(cornerRadius:4).fill(color))
                VStack(alignment:.leading,spacing:3) {
                    Text(when+"  "+entry.game.group).font(AppFonts.ui(11)).foregroundStyle(AnalysisInk.ink2).lineLimit(1)
                    Text(players).font(AppFonts.ui(13,bold:true)).foregroundStyle(.white).lineLimit(1)
                }
                Spacer(minLength:6)
                VStack(alignment:.trailing,spacing:3) {
                    Text("\(entry.game.moves)手").font(AppFonts.ui(12,bold:true)).foregroundStyle(.white)
                    Text(ending).font(AppFonts.ui(11)).foregroundStyle(AnalysisInk.ink2).lineLimit(1)
                }
            }.padding(.vertical,8)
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
                    Text("棋譜の先手・後手欄に載っている自分のアカウント名を選んでください。複数サイトのアカウントを同時に選べます。段位・レーティングの表記、全角/半角、大文字/小文字は区別せずに照合します。").font(AppFonts.style(13,.footnote))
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
