import XCTest
import SwiftUI
@testable import BeniShogi

final class CoreTests:XCTestCase {
    func testUnchosenForkFollowsOriginalRecord()throws {
        let record=try KifParser.parse(String(contentsOf:fixture("kif"),encoding:.utf8))
        var session=CurrentSession();session.study=record;session.cursor=64
        let at64=try Position(record.positions[64])
        let move=try XCTUnwrap(try Rules.legal(at64).first(where:{(try? Rules.apply(at64,$0).sfen) != record.positions[65]}))
        XCTAssertTrue(session.focusStudyPly(64))
        session.appendStudyPosition(try Rules.apply(at64,move).sfen,label:"65手目 "+at64.notation(move));let variation=session.studyNode
        for _ in 0..<2 {let p=try Position(session.study.positions[session.cursor]);let m=try XCTUnwrap(try Rules.legal(p).first);session.appendStudyPosition(try Rules.apply(p,m).sfen,label:"続き")}
        let variationEnd=session.study.positions.last!;XCTAssertEqual(session.study.moves,67)
        let line=session.studyLine;XCTAssertEqual(line.count,68);XCTAssertEqual(line[65].total,2);XCTAssertEqual(line[65].branch,1);XCTAssertTrue(line[67].offMain);XCTAssertFalse(line[64].offMain)
        let alts=session.studyAlternatives(variation);XCTAssertEqual(alts.map{$0.node},[65,variation]);XCTAssertEqual(alts.map{$0.following},[14,2]);XCTAssertEqual(alts.map{$0.shown},[false,true])
        // Stepping back past the fork without choosing a branch resumes the original record.
        for ply in stride(from:66,through:64,by:-1){XCTAssertTrue(session.focusStudyPly(ply))}
        XCTAssertEqual(session.study.moves,79);XCTAssertEqual(session.studyBranchesAfterCursor,2);XCTAssertFalse(session.studyLine.last!.offMain);XCTAssertTrue(session.focusStudyPly(65));XCTAssertEqual(session.studyNode,65);XCTAssertEqual(session.study.positions[65],record.positions[65])
        XCTAssertTrue(session.focusStudyPly(session.study.moves));XCTAssertEqual(session.study.positions[session.cursor],record.positions[79])
        let main=session.studyRows.first{$0.id==65},branch=session.studyRows.first{$0.id==variation}
        XCTAssertEqual(main?.branch,1);XCTAssertEqual(branch?.branch,2);XCTAssertEqual(branch?.total,2)
        // A branch chosen from the move list is kept by later prev/next until the main line is chosen again.
        XCTAssertTrue(session.selectStudyNode(variation));XCTAssertTrue(session.focusStudyPly(60));XCTAssertTrue(session.focusStudyPly(session.study.moves));XCTAssertEqual(session.study.positions[session.cursor],variationEnd)
        XCTAssertTrue(session.selectStudyNode(70));XCTAssertTrue(session.focusStudyPly(60));XCTAssertTrue(session.focusStudyPly(session.study.moves));XCTAssertEqual(session.study.positions[session.cursor],record.positions[79])
    }
    func testPersistentThreeWayVariationAt65()throws {
        let record=try KifParser.parse(String(contentsOf:fixture("kif"),encoding:.utf8))
        var session=CurrentSession();session.study=record;session.cursor=64
        var roots=[65],tips=[79],endings=[record.positions[79]]
        let at64=try Position(record.positions[64])
        let alternatives=try Rules.legal(at64).filter{(try? Rules.apply(at64,$0).sfen) != record.positions[65]}
        for move in alternatives.prefix(2) {
            XCTAssertTrue(session.selectStudyNode(64));let next=try Rules.apply(at64,move)
            session.appendStudyPosition(next.sfen,label:"65手目 "+at64.notation(move));roots.append(session.studyNode)
            session.scores[65]=Evaluation(value:roots.count*111)
            for _ in 0..<3 {let p=try Position(session.study.positions[session.cursor]);let m=try XCTUnwrap(try Rules.legal(p).first);session.appendStudyPosition(try Rules.apply(p,m).sfen,label:"続き")}
            tips.append(session.studyNode);endings.append(session.study.positions.last!)
        }
        XCTAssertEqual(roots.count,3);XCTAssertEqual(session.studyRows.filter{$0.ply==65 && $0.total==3}.count,3)
        for branch in [0,2,1,0,1,2] {
            XCTAssertTrue(session.selectStudyNode(roots[branch]));XCTAssertEqual(session.cursor,65)
            XCTAssertEqual(session.study.positions.last,endings[branch]);if branch>0{XCTAssertEqual(session.scores[65]?.value,(branch+1)*111)}
            XCTAssertTrue(session.selectStudyNode(tips[branch]));XCTAssertEqual(session.study.positions[session.cursor],endings[branch])
        }
        // A nested branch cannot overwrite the first branch's later record.
        XCTAssertTrue(session.selectStudyNode(roots[1]));let p=try Position(session.study.positions[session.cursor]);let m=try Rules.legal(p)[1]
        session.appendStudyPosition(try Rules.apply(p,m).sfen,label:"入れ子の分岐");let nested=session.studyNode
        XCTAssertTrue(session.selectStudyNode(tips[1]));XCTAssertEqual(session.study.positions.last,endings[1]);XCTAssertTrue(session.selectStudyNode(nested))
        let dir=FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString),store=try RecordStore(root:dir)
        defer{try? FileManager.default.removeItem(at:dir)}
        session.captureStudyTree();try store.saveCurrent(session);session=try store.current();XCTAssertEqual(session.studyNode,nested)
        XCTAssertTrue(session.selectStudyNode(tips[1]));for branch in 0..<3{XCTAssertTrue(session.selectStudyNode(roots[branch]));XCTAssertEqual(session.study.positions.last,endings[branch])}
        XCTAssertTrue(session.selectStudyNode(64));let count=session.studyRows.count
        session.appendStudyPosition(record.positions[65],label:record.labels[65]);XCTAssertEqual(session.studyNode,65);XCTAssertEqual(session.studyRows.count,count);XCTAssertEqual(session.study.moves,79)
        // Old current.json files have no tree; they migrate from their intact linear record.
        var legacy=CurrentSession();legacy.study=record;legacy.cursor=64
        let encoded=try JSONEncoder().encode(legacy);var object=try JSONSerialization.jsonObject(with:encoded) as! [String:Any];object.removeValue(forKey:"studyTree")
        legacy=try JSONDecoder().decode(CurrentSession.self,from:JSONSerialization.data(withJSONObject:object));XCTAssertNil(legacy.studyTree);XCTAssertTrue(legacy.selectStudyNode(65));XCTAssertEqual(legacy.study.moves,79)
        var invalid=session.studyTree!;invalid.nodes[65].parent=65;XCTAssertThrowsError(try invalid.validate())
    }
    func testCandidateArrowGeometry() {
        let size=CGSize(width:400,height:418.6),unit:CGFloat=40
        let source=CandidateArrowGeometry.center(54,size:size),target=CandidateArrowGeometry.center(45,size:size)
        XCTAssertEqual(source.x,target.x,accuracy:0.001);XCTAssertGreaterThan(source.y,target.y)
        var lastWidth=CGFloat.greatestFiniteMagnitude
        for rank in 1...3{let path=CandidateArrowGeometry.path(source:CGPoint(x:120,y:220),target:CGPoint(x:120,y:60),unit:unit,rank:rank,side:1)
            XCTAssertTrue(path.contains(CGPoint(x:120,y:140)));XCTAssertFalse(path.contains(CGPoint(x:120,y:59)))
            XCTAssertLessThan(path.boundingRect.width,lastWidth);lastWidth=path.boundingRect.width
        }
        XCTAssertGreaterThan(CandidateArrowGeometry.opacities[0],CandidateArrowGeometry.opacities[1]);XCTAssertGreaterThan(CandidateArrowGeometry.opacities[1],CandidateArrowGeometry.opacities[2])
        for side in [1,-1]{let drop=CandidateArrowGeometry.path(source:nil,target:CGPoint(x:120,y:120),unit:unit,rank:1,side:side);XCTAssertTrue(drop.contains(CGPoint(x:120,y:120+CGFloat(side)*10)));XCTAssertFalse(drop.contains(CGPoint(x:120,y:120-CGFloat(side)*10)))}
        let knight=CandidateArrowGeometry.path(source:CGPoint(x:120,y:220),target:CGPoint(x:160,y:140),unit:unit,rank:1,side:1)
        XCTAssertTrue(knight.contains(CGPoint(x:140,y:180)))
    }
    func fixture(_ ext:String)throws->URL {try XCTUnwrap(Bundle(for:Self.self).url(forResource:"quest79",withExtension:ext))}
    func testQuestEveryPositionAndNotation()throws {
        let source=try String(contentsOf:fixture("kif"),encoding:.utf8),record=try KifParser.parse(source)
        let oracle=try JSONSerialization.jsonObject(with:Data(contentsOf:fixture("json"))) as! [String:Any]
        let expected=oracle["positions"] as! [String],moves=oracle["moves"] as! [String]
        XCTAssertEqual(record.moves,79);XCTAssertEqual(record.positions,expected);XCTAssertEqual(record.sente,"ppap99(1715)");XCTAssertEqual(record.gote,"hiroponman(1702)");XCTAssertEqual(record.result,"詰み")
        for i in 0..<80 {let p=try Position(record.positions[i]);XCTAssertEqual(p.sfen,expected[i]);XCTAssertEqual(p.side,i%2==0 ? 1:-1);if i<79{let m=Move(usi:moves[i]);XCTAssertTrue(try Rules.legal(p).contains(m));XCTAssertEqual(try Rules.apply(p,m).sfen,expected[i+1])}}
        let last=try Position(record.positions[79]);XCTAssertTrue(Rules.checked(last));XCTAssertTrue(try Rules.legal(last).isEmpty)
        let variant=source.replacingOccurrences(of:"(47)",with:"（４７）").replacingOccurrences(of:" ",with:"　").replacingOccurrences(of:"\n",with:"\r\n")
        XCTAssertEqual(try KifParser.parse(variant).positions,expected)
        XCTAssertThrowsError(try KifParser.parse(source.replacingOccurrences(of:"79 ８三金打",with:"79 ８三歩打"))){XCTAssertTrue($0.localizedDescription.contains("79手目"))}
        XCTAssertThrowsError(try KifParser.parse(source.replacingOccurrences(of:"手合割：平手",with:"手合割：二枚落ち")))
        XCTAssertThrowsError(try KifParser.parse("ordinary clipboard text"))
    }
    func testLegalTargetsPinsDropsAndPromotion()throws {
        let p=try Position();XCTAssertEqual(try Rules.legal(p).count,30)
        let pawn=try Rules.legal(p).filter{$0.source==54};XCTAssertEqual(pawn.map(\.destination),[45])
        XCTAssertThrowsError(try Rules.apply(p,Move(usi:"9g9e")))
        // Gold is pinned on the rook's file; sideways moves would expose its king.
        var pin=try Position("4k4/9/9/4r4/9/9/4G4/9/4K4 b - 1")
        XCTAssertFalse(try Rules.legal(pin).contains(Move(usi:"5g4g")));XCTAssertTrue(try Rules.legal(pin).contains(Move(usi:"5g5f")))
        pin.hands[0][1]=1;pin.board[54]=1
        let drops=try Rules.legal(pin).filter{$0.drop==1};XCTAssertFalse(drops.contains{$0.destination%9==0 || $0.destination/9==0})
        let pro=try Position("4k4/P8/9/9/9/9/9/9/4K4 b - 1");let promotion=try Rules.legal(pro).filter{$0.source==9};XCTAssertEqual(promotion.count,1);XCTAssertTrue(promotion[0].promotes)
        var free=try Position();XCTAssertTrue(free.freeMove(source:54,drop:0,side:1,to:36));XCTAssertEqual(free.board[36],1);XCTAssertEqual(free.board[54],0)
        // Transfer one opposing pawn to hand, keeping the legal total of 18 pawns.
        free.board[18]=0;free.hands[0][1]=1;XCTAssertTrue(free.freeMove(source:nil,drop:1,side:1,to:45));XCTAssertEqual(free.analysisProblem,"二歩の局面です")
        XCTAssertThrowsError(try Rules.legal(free))
        let illegalTurn=try Position("4k4/9/4R4/9/9/9/9/9/4K4 b - 1")
        XCTAssertEqual(illegalTurn.analysisProblem,"手番ではない側の玉に王手がかかっています")
        XCTAssertThrowsError(try Rules.legal(illegalTurn))
    }
    /// 成績分析 on the real importer and archive: the 26 games of tests/fixtures/analysis_games.txt (Android's
    /// KifuTest uses the same file and numbers) plus the Quest record, a CPU match and a copy without its text.
    func testRecordAnalysisOfArchivedCopies()throws {
        let url=try XCTUnwrap(Bundle(for:Self.self).url(forResource:"analysis_games",withExtension:"txt"))
        let games=try String(contentsOf:url,encoding:.utf8).components(separatedBy:"=====\n").filter{!$0.trimmingCharacters(in:.whitespacesAndNewlines).isEmpty}
        XCTAssertEqual(games.count,26)
        let dir=FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString),store=try RecordStore(root:dir)
        defer{try? FileManager.default.removeItem(at:dir)}
        let moves=[86,71,104,58,123,47,139,95,64,81,112,77,150,66,39,98,54,117,73,91,91,109,88,57,121,45]
        for (i,game) in games.enumerated(){let r=try KifParser.parse(game);XCTAssertEqual(r.moves,moves[i],"game \(i)");try store.save(r)}
        try store.save(try KifParser.parse(String(contentsOf:fixture("kif"),encoding:.utf8)))
        var match=GameRecord();let p=try Position(),move=try XCTUnwrap(try Rules.legal(p).first);match.positions.append(try Rules.apply(p,move).sfen);match.labels.append("1手目");match.result="投了";try store.save(match)
        var legacy=GameRecord();legacy.id="legacy-copy";legacy.source="import";legacy.original="";try store.save(legacy)
        let (entries,withoutText)=KifuStats.entries(try store.list())
        XCTAssertEqual(entries.count,27);XCTAssertEqual(withoutText,1)
        let accounts=["kento_k","Kento24","kento_81","kento_q","kento_l"],s=KifuStats(entries,accounts:accounts,filter:"")
        XCTAssertEqual(s.records,27);XCTAssertEqual(s.mine.count,24);XCTAssertEqual(s.unmatched,3)
        XCTAssertEqual("\(s.all.wins)-\(s.all.losses)-\(s.all.draws)-\(s.all.other)","9-13-1-1");XCTAssertEqual(KifuStats.percent(s.all.rate),"40.9%")
        XCTAssertEqual("\(s.sente.wins)-\(s.sente.losses)-\(s.sente.draws)-\(s.sente.other)","6-6-1-1");XCTAssertEqual("\(s.gote.wins)-\(s.gote.losses)-\(s.gote.draws)-\(s.gote.other)","3-7-0-0")
        XCTAssertEqual(s.lossBuckets,[0,1,3,5,3,1,0,0]);XCTAssertEqual(s.winBuckets,[0,3,2,2,1,1,0,0])
        XCTAssertEqual(s.lossReasons.map{"\($0.0)=\($0.1)"},["投了=10","時間切れ=3"]);XCTAssertEqual(s.winReasons.map{"\($0.0)=\($0.1)"},["投了=7","時間切れ=1","詰み=1"])
        XCTAssertEqual(s.rollingRates.count,22);XCTAssertEqual(s.firstDate,"2026/08/18 21:03");XCTAssertEqual(s.lastDate,"2026/11/28 20:08")
        XCTAssertEqual(s.groups.first?.0,"将棋ウォーズ(10分切れ負け)")
        // Form, streaks, 貯金, months, time of day, weekday, opponent strength, openings and the takeaways (same values as KifuTest).
        func t(_ x:KifuStats.Tally)->String {"\(x.wins)-\(x.losses)-\(x.draws)-\(x.other)"}
        XCTAssertEqual(s.recent.map{$0.result == .win ? "W":$0.result == .loss ? "L":$0.result == .draw ? "D":"O"}.joined(),"LLWWDWWWLLLLWLWWWOLL")
        XCTAssertEqual(s.balance,[-1,-2,-3,-4,-5,-6,-5,-4,-3,-2,-1,-2,-3,-4,-5,-4,-5,-4,-3,-2,-3,-4])
        XCTAssertEqual("\(s.streak) \(s.longestWins) \(s.longestLosses) \(s.last.wins)-\(s.last.losses)","-2 3 6 4-6")
        XCTAssertEqual(s.months.map{"\($0.0)=\(t($0.1))"},["2026/08=0-3-0-0","2026/09=3-3-1-0","2026/10=3-4-0-0","2026/11=3-3-0-1"])
        XCTAssertEqual(s.timeBands.map(t),["1-4-0-0","2-0-0-0","3-9-1-1","3-0-0-0"]);XCTAssertEqual(s.weekdays.map(t),["1-2-0-0","1-3-0-0","1-3-1-0","2-1-0-0","0-0-0-1","1-3-0-0","3-1-0-0"])
        XCTAssertEqual(s.strength.map(t),["0-1-0-0","4-6-0-0","2-1-0-0"]);XCTAssertEqual(s.compared,14)
        XCTAssertEqual(s.openings.map{"\($0.0)=\(t($0.1))"},["四間飛車=3-3-0-0","居飛車=0-2-0-0","三間飛車=1-0-0-0","向かい飛車=0-1-0-0"])
        XCTAssertEqual(s.insights(),["直近10局は4勝6敗（40.0%）で、通算の勝率（40.9%）とほぼ同じです。","いま2連敗中です（最長連勝3・最長連敗6）。","先手の勝率（50.0%）が後手（30.0%）より20.0ポイント高いです。","負けた将棋は81〜100手が最も多く、5局です。","負け方は投了が10局（77%）、時間切れが3局（23%）です。","相手の段級・レートとの比較では、格上に0勝1敗、同格に4勝6敗、格下に2勝1敗です。","勝率が最も高い時間帯は深夜（23〜5時）の100.0%です。","指し手から判定した自分の戦法は居飛車が最も多く19局、勝率35.3%です。","相手の戦法では、三間飛車を相手にした勝率が最も低く0.0%（0勝3敗）です。","棋譜に記載の戦型では四間飛車が最も多く6局、勝率50.0%です。"])
        // 戦型 judged from the moves of every imported game (same values as KifuTest).
        XCTAssertEqual("\(s.styled)/\(s.unstyled)","24/0");XCTAssertEqual(s.forms.map(t),["5-7-1-1","1-4-0-0","2-1-0-0","1-1-0-0"])
        XCTAssertEqual(s.myStyles.map(t),["6-11-1-1","1-0-0-0","2-0-0-0","0-2-0-0","0-0-0-0"]);XCTAssertEqual(s.opponentStyles.map(t),["7-8-1-1","0-2-0-0","2-0-0-0","0-3-0-0","0-0-0-0"])
        XCTAssertEqual(KifuStats.strength("a 十二段")?.value,12);XCTAssertEqual(KifuStats.strength("a ３級")?.value,-2);XCTAssertEqual(KifuStats.strength("kento_81 R1650")?.value,1650);XCTAssertNil(KifuStats.strength("Kento24"))
        XCTAssertEqual(KifuStats.weekday(2000,2,29),1);XCTAssertEqual(KifuStats.percent(0.00125),"0.1%")
        let wars=KifuStats(entries,accounts:accounts,filter:"site:将棋ウォーズ");XCTAssertEqual("\(wars.all.wins)-\(wars.all.losses)","4-6")
        XCTAssertEqual(KifuStats.candidateNames(entries).first?.0,"kento_k")
        // The mate without a written result (game 20) is a win through the importer's own result.
        let mate=try XCTUnwrap(entries.first{$0.game.black.hasPrefix("kento_q(1698)")});XCTAssertEqual(mate.game.outcome,.blackWin);XCTAssertEqual(mate.game.reason,"詰み")
        let defaults=try XCTUnwrap(UserDefaults(suiteName:"analysis-test-"+UUID().uuidString))
        AnalysisSettings.save(accounts:accounts,filter:"event:x",defaults);XCTAssertEqual(AnalysisSettings.accounts(defaults),accounts);XCTAssertEqual(AnalysisSettings.filter(defaults),"event:x")
        AnalysisSettings.reset(defaults);XCTAssertTrue(AnalysisSettings.accounts(defaults).isEmpty)
    }
    /// 戦型 from the moves: real openings (tests/fixtures/opening_games.txt, legal by python-shogi) through the
    /// real importer and archive; the same values as Android's KifuTest.
    func testOpeningsJudgedFromMoves()throws {
        let url=try XCTUnwrap(Bundle(for:Self.self).url(forResource:"opening_games",withExtension:"txt"))
        let games=try String(contentsOf:url,encoding:.utf8).components(separatedBy:"=====\n").filter{!$0.trimmingCharacters(in:.whitespacesAndNewlines).isEmpty}
        XCTAssertEqual(games.count,12)
        let dir=FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString),store=try RecordStore(root:dir)
        defer{try? FileManager.default.removeItem(at:dir)}
        for game in games{try store.save(try KifParser.parse(game))}
        let entries=KifuStats.entries(try store.list()).entries
        let judged=Dictionary(uniqueKeysWithValues:entries.map{($0.game.black+"/"+$0.game.white,$0.opening.map{"\(KifuOpening.styles[$0.black])|\(KifuOpening.styles[$0.white])|\($0.kind<0 ? "-":KifuOpening.kinds[$0.kind])"} ?? "none")})
        XCTAssertEqual(judged["kento_s 二段/yokofu_k 二段"],"居飛車|居飛車|横歩取り");XCTAssertEqual(judged["kakugawari_t 二段/kento_s 二段"],"居飛車|居飛車|角換わり")
        XCTAssertEqual(judged["kento_s 二段/aigakari_m 三段"],"居飛車|居飛車|相掛かり");XCTAssertEqual(judged["yagura_h 二段/kento_s 二段"],"居飛車|居飛車|矢倉")
        XCTAssertEqual(judged["kento_s 二段/ibisha_r 二段"],"四間飛車|居飛車|-");XCTAssertEqual(judged["kento_s 二段/gokigen_n 二段"],"居飛車|中飛車|-")
        XCTAssertEqual(judged["ishida_w 二段/kento_s 二段"],"三間飛車|居飛車|-");XCTAssertEqual(judged["kento_s 二段/aifuri_z 二段"],"向かい飛車|三間飛車|-")
        XCTAssertEqual(judged["ibisha_q 二段/kento_s 二段"],"居飛車|四間飛車|-");XCTAssertEqual(judged["kento_s 二段/ibisha_v 二段"],"三間飛車|居飛車|-")
        XCTAssertEqual(judged["kento_s 二段/gangi_y 二段"],"居飛車|居飛車|その他の相居飛車");XCTAssertEqual(judged["kento_s 二段/tanshu_x 二段"],"none")
        func t(_ x:KifuStats.Tally)->String {"\(x.wins)-\(x.losses)-\(x.draws)-\(x.other)"}
        let s=KifuStats(entries,accounts:["kento_s"],filter:"")
        XCTAssertEqual(s.mine.count,12);XCTAssertEqual("\(s.styled)/\(s.unstyled)","11/1")
        XCTAssertEqual(s.forms.map(t),["4-1-0-0","0-2-0-0","2-1-0-0","0-1-0-0"]);XCTAssertEqual(s.myStyles.map(t),["4-3-0-0","0-0-0-0","2-0-0-0","0-1-0-0","0-1-0-0"])
        XCTAssertEqual(s.opponentStyles.map(t),["6-2-0-0","0-1-0-0","0-0-0-0","0-2-0-0","0-0-0-0"]);XCTAssertEqual(s.kinds.map(t),["1-0-0-0","0-1-0-0","1-0-0-0","1-0-0-0","1-0-0-0"])
        XCTAssertTrue(s.insights().contains("指し手から判定した自分の戦法は居飛車が最も多く7局、勝率57.1%です。"))
        let shiken=KifuStats(entries,accounts:["kento_s"],filter:"style:四間飛車");XCTAssertEqual("\(shiken.all.wins)-\(shiken.all.losses)","2-0");XCTAssertEqual(shiken.filteredOut,10)
        XCTAssertEqual(KifuStats(entries,accounts:["kento_s"],filter:"versus:三間飛車").all.losses,2);XCTAssertEqual(KifuStats(entries,accounts:["kento_s"],filter:"kind:矢倉").mine.count,1)
        XCTAssertEqual(KifuStats.filterLabel("style:四間飛車"),"自分が四間飛車")
        XCTAssertEqual(KifuOpening(black:0,white:2,kind:-1).describe,"先手 居飛車・後手 四間飛車（対抗形）");XCTAssertEqual(KifuOpening(black:4,white:3,kind:-1).describe,"先手 向かい飛車・後手 三間飛車（相振り飛車）")
        XCTAssertEqual(KifuOpening(black:0,white:0,kind:KifuOpening.kakugawari).describe,"角換わり（相居飛車）");XCTAssertEqual(KifuOpening(black:0,white:0,kind:KifuOpening.other).describe,"その他の相居飛車")
    }
    func testDurableIndependentArchive()throws {
        let dir=FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString),store=try RecordStore(root:dir)
        defer{try? FileManager.default.removeItem(at:dir)}
        XCTAssertTrue(try store.list().isEmpty)
        let original=try KifParser.parse(String(contentsOf:fixture("kif"),encoding:.utf8));try store.save(original);try store.save(original);XCTAssertEqual(try store.list().count,1)
        let reopened=try RecordStore(root:dir).read(original.id);XCTAssertEqual(reopened,original)
        var working=reopened;working.positions=Array(working.positions.prefix(41));working.labels=Array(working.labels.prefix(41));XCTAssertEqual(try store.read(original.id).moves,79)
        var current=CurrentSession();current.study=working;current.cursor=40;try store.saveCurrent(current);XCTAssertEqual(try RecordStore(root:dir).current().study,working)
        var match=GameRecord();let p=try Position(),move=try XCTUnwrap(try Rules.legal(p).first),after=try Rules.apply(p,move);match.positions.append(after.sfen);match.labels.append("1手目 "+p.notation(move));try store.save(match);match.result="後手勝ち・投了";try store.save(match)
        XCTAssertEqual(try store.list().count,2);XCTAssertEqual(try store.read(match.id).moves,1);XCTAssertTrue(try store.read(match.id).result.contains("投了"))
        try Data("corrupted".utf8).write(to:dir.appendingPathComponent("broken.record.json"));XCTAssertEqual(try store.list().count,2);XCTAssertEqual(store.damaged,1)
        XCTAssertThrowsError(try store.read("../escape"))
        var bad=original;bad.labels=[];XCTAssertThrowsError(try store.save(bad));XCTAssertEqual(try store.read(original.id),original)
    }
    @MainActor func testClockPauseTimeoutAndMatchRetention()throws {
        let dir=FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString),store=try RecordStore(root:dir)
        defer{try? FileManager.default.removeItem(at:dir)}
        let model=AppModel(store:store);model.enter(.match);model.startMatch();let id=model.session.match.id
        model.sceneActive(false);let left=model.session.clocks;Thread.sleep(forTimeInterval:0.02);model.tick();XCTAssertEqual(model.session.clocks,left)
        model.sceneActive(true);model.session.clocks[0]=0.001;Thread.sleep(forTimeInterval:0.01);model.tick();XCTAssertEqual(model.session.winner,-1);XCTAssertTrue(try store.read(id).result.contains("時間切れ"))
        model.restartMatch();XCTAssertNotEqual(model.session.match.id,id);XCTAssertTrue(try store.read(id).result.contains("時間切れ"));model.sceneActive(false)
    }
    @MainActor func testMatchOptionsAndReplaySound()throws {
        let defaults=UserDefaults.standard,keys=["match_minutes","match_human_side","match_level","sound","volume"]
        let old=keys.map{defaults.object(forKey:$0)}
        defer{for (key,value) in zip(keys,old){defaults.set(value,forKey:key)}}
        let dir=FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString),store=try RecordStore(root:dir)
        defer{try? FileManager.default.removeItem(at:dir)}
        let model=AppModel(store:store,premium:{true});model.enter(.match)
        var lastNodes=0,lastTime=0
        for level in 1...10{let options=MatchOptions(minutes:3,humanSide:1,level:level);XCTAssertGreaterThan(options.nodes,lastNodes);XCTAssertGreaterThan(options.milliseconds,lastTime);lastNodes=options.nodes;lastTime=options.milliseconds}
        for minutes in MatchOptions.times{for side in [1,-1]{
            let options=MatchOptions(minutes:minutes,humanSide:side,level:10);model.applyMatchOptions(options)
            XCTAssertEqual(model.matchOptions,options);XCTAssertEqual(model.session.clocks,[Double(minutes*60),Double(minutes*60)]);XCTAssertEqual(model.humanSide,side)
            XCTAssertEqual(side==1 ? model.session.match.sente:model.session.match.gote,"あなた")
            XCTAssertEqual(try store.current().match.matchOptions,options)
        }}
        let record=try KifParser.parse(String(contentsOf:fixture("kif"),encoding:.utf8));model.open(record)
        defaults.set(true,forKey:"sound");defaults.set(65.0,forKey:"volume")
        let count=model.soundPlayCount;model.seek(78);XCTAssertEqual(model.soundPlayCount,count+1)
        model.seek(78);XCTAssertEqual(model.soundPlayCount,count+1)
        model.seek(79);XCTAssertEqual(model.soundPlayCount,count+2)
        defaults.set(false,forKey:"sound");model.seek(78);XCTAssertEqual(model.soundPlayCount,count+2)
        defaults.set(true,forKey:"sound");defaults.set(0.0,forKey:"volume");model.seek(79);XCTAssertEqual(model.soundPlayCount,count+2)
        model.sceneActive(false)
        let data=try JSONEncoder().encode(CurrentSession());let legacy=try JSONDecoder().decode(CurrentSession.self,from:data)
        XCTAssertNil(legacy.match.matchOptions)
    }
    func testGraphSweepPlanner(){
        let positions=(0..<6).map{"p\($0)"};var scores=[Int:Evaluation]();var skipped=Set<String>()
        XCTAssertEqual(GraphSweep.nodes,50000);XCTAssertEqual(GraphSweep.milliseconds,750)
        XCTAssertEqual(GraphSweep.next(positions:positions,scores:scores,cursor:5,skipped:skipped),0)
        XCTAssertEqual(GraphSweep.next(positions:positions,scores:scores,cursor:0,skipped:skipped),1,"the current position is left to the live analysis")
        scores[0]=Evaluation(value:30);skipped.insert(GraphSweep.key(1,"p1"));XCTAssertEqual(GraphSweep.next(positions:positions,scores:scores,cursor:5,skipped:skipped),2)
        XCTAssertEqual(GraphSweep.progress(positions:positions,scores:scores,skipped:skipped),GraphSweep.Progress(done:2,total:6))
        XCTAssertFalse(skipped.contains(GraphSweep.key(3,"p1")),"a repeated board at another ply is not skipped")
        for i in 2..<5{scores[i]=Evaluation(value:i)};XCTAssertNil(GraphSweep.next(positions:positions,scores:scores,cursor:5,skipped:skipped))
        XCTAssertEqual(GraphSweep.scored(positions:positions,scores:scores),4)
    }
    /// Opening a record scores every position for the graph, first to last, with the one embedded engine.
    @MainActor func testOpenedRecordFillsWholeGraph()async throws {
        let dir=FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString),store=try RecordStore(root:dir)
        defer{try? FileManager.default.removeItem(at:dir)}
        let model=AppModel(store:store);let record=try KifParser.parse(String(contentsOf:fixture("kif"),encoding:.utf8));model.open(record)
        XCTAssertEqual(model.session.cursor,79);XCTAssertTrue(model.analysisStatus.contains("詰み"));XCTAssertNotNil(model.graphProgress,"sweep starts on open")
        var order=[Int]();for _ in 0..<3000{let missing=(0..<80).filter{model.session.scores[$0]==nil};if order.last != missing.first,let first=missing.first{order.append(first)};if missing.isEmpty && model.graphProgress==nil{break};try await Task.sleep(nanoseconds:100_000_000)}
        XCTAssertNil(model.graphProgress);XCTAssertEqual((0..<80).filter{model.session.scores[$0] != nil}.count,80,"every position has a graph score")
        XCTAssertEqual(order,order.sorted(),"filled from the first position to the last");XCTAssertGreaterThanOrEqual(model.graphSearches,79)
        XCTAssertLessThan(abs(model.session.scores[0]!.value),400);XCTAssertEqual(model.session.scores[78]?.graph,2000);XCTAssertEqual(model.session.scores[79],Evaluation(value:1,mate:true))
        XCTAssertEqual(try store.current().scores.count,80,"graph saved")
        // After the graph is complete, a move to another position goes straight to the live analysis.
        let searches=model.graphSearches;model.seek(40);for _ in 0..<300{if !model.candidates.isEmpty{break};try await Task.sleep(nanoseconds:100_000_000)}
        XCTAssertFalse(model.candidates.isEmpty);XCTAssertEqual(model.graphSearches,searches);XCTAssertNil(model.graphProgress)
        model.sceneActive(false)
    }
    func testRealEmbeddedNNUEAndContinuousSearch()async throws {
        let p=try Position(),complete=expectation(description:"native NNUE reply")
        NativeEngine.shared.search(p,continuous:false,nodes:3000){result in switch result{case .failure(let error):XCTFail(error.localizedDescription);case .success(let update):if let best=update.best{XCTAssertTrue((try? Rules.legal(p).contains(Move(usi:best)))==true);XCTAssertGreaterThan(update.nodes,0);complete.fulfill()}}}
        await fulfillment(of:[complete],timeout:30)
        let progressing=expectation(description:"real unbounded NNUE updates"),lock=NSLock();var visits=[Int]()
        NativeEngine.shared.search(p,continuous:true){result in switch result{case .failure(let error):XCTFail(error.localizedDescription);case .success(let update):lock.lock();defer{lock.unlock()};guard visits.count<2 else{return};if let previous=visits.last{if update.nodes<=previous{return}};visits.append(update.nodes);XCTAssertEqual(update.candidates.count,3);XCTAssertTrue(update.candidates.allSatisfy{(try? Rules.legal(p).contains($0.move))==true});if visits.count==2{progressing.fulfill();NativeEngine.shared.cancel()}}}
        await fulfillment(of:[progressing],timeout:30);NativeEngine.shared.cancel()
    }
}
