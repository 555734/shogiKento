package com.presentsoft.shogi3minutes;
import java.io.*;import java.nio.charset.StandardCharsets;import java.nio.file.*;import java.util.*;

/**
 * Record analysis (成績分析): the copied records go through the real importer (KifRecord), the real
 * archive (SavedRecord, RecordStore) and then KifuParser/KifuStats. tests/fixtures/analysis_games.txt
 * holds 26 legal games in the header styles of several services; TRUTH is the generator's own result
 * for each of them (who won, moves, how it ended), independent of the parser.
 */
public final class KifuTest {
 static int checks;static void ok(boolean b,String why){checks++;if(!b)throw new AssertionError(why);}
 static void eq(Object actual,Object expected,String why){ok(Objects.equals(actual,expected),why+": expected "+expected+" but was "+actual);}
 // sente, gote, moves, winner (B/W, D draw, A aborted, U unknown), reason
 static final String[][] TRUTH={
  {"kento_k 三段","hayabusa_77 三段","86","W","投了"},{"sakura_moon 二段","kento_k 三段","71","B","投了"},{"kento_k 三段","Tsume_Master 四段","104","W","時間切れ"},
  {"ginga_rider 三段","kento_k 三段","58","W","投了"},{"kento_k 三段","nekoneko2 二段","123","B","投了"},{"kento_k 三段","river_side 三段","47","B","投了"},
  {"oushou_dream 三段","kento_k 三段","139","B","時間切れ"},{"momiji_44 四段","kento_k 四段","95","B","投了"},{"kento_k 四段","blue_falcon 四段","64","W","投了"},
  {"kento_k 四段","kento_k2 二段","81","B","投了"},{"Kento24","hanabi24","112","W","投了"},{"yamato_s","Kento24","77","B","投了"},
  {"Kento24","ishida_ryu","150","D","千日手"},{"kurogane","Kento24","66","W","投了"},{"Kento24","shiro_bishop","39","A","中断"},
  {"kento_81","Dojo_Walker","98","W","投了"},{"Sensei_Lee","kento_81","54","W","投了"},{"kento_81","haru_kaze","117","B","時間切れ"},
  {"kento_q(1702)","kinoko_ou(1688)","73","B","投了"},{"tako_yaki(1745)","kento_q(1710)","91","B","投了"},{"kento_q(1698)","sora_tobu(1650)","91","B","詰み"},
  {"hikari_go(1733)","kento_q(1715)","109","B","投了"},{"Kento_L","takeshi_r","88","W","投了"},{"haneda_k","kento_l","57","B","時間切れ"},
  {"名人","挑戦者","121","B","投了"},{"先手の人","後手の人","45","U","結果記載なし"}};
 static final List<String> ACCOUNTS=Arrays.asList("kento_k","Kento24","kento_81","kento_q","kento_l");

 static List<String> games(Path fixtures)throws IOException{
  ArrayList<String> out=new ArrayList<>();
  for(String part:Files.readString(fixtures.resolve("analysis_games.txt"),StandardCharsets.UTF_8).split("=====\n"))if(!part.trim().isEmpty())out.add(part);
  return out;
 }
 static String tallies(KifuStats.Tally[] t){StringBuilder b=new StringBuilder("[");for(int i=0;i<t.length;i++){if(i>0)b.append(", ");b.append(tally(t[i]));}return b.append("]").toString();}
 static String tallies(Map<String,KifuStats.Tally> t){StringBuilder b=new StringBuilder("{");for(Map.Entry<String,KifuStats.Tally> e:t.entrySet()){if(b.length()>1)b.append(", ");b.append(e.getKey()).append("=").append(tally(e.getValue()));}return b.append("}").toString();}
 static String tally(KifuStats.Tally t){return t.wins+"-"+t.losses+"-"+t.draws+"-"+t.other;}
 static int outcomeOf(String w){switch(w){case "B":return KifuParser.BLACK_WIN;case "W":return KifuParser.WHITE_WIN;case "D":return KifuParser.DRAW;case "A":return KifuParser.ABORTED;default:return KifuParser.UNKNOWN;}}

 public static void main(String[] args)throws Exception{
  Path fixtures=Path.of(args.length>0?args[0]:"tests/fixtures");
  List<String> texts=games(fixtures);eq(texts.size(),26,"fixture games");

  // 1. Each game through the real importer and archive, then its metadata.
  File dir=Files.createTempDirectory("kifu-analysis").toFile();RecordStore store=new RecordStore(dir);
  for(int i=0;i<texts.size();i++){
   KifRecord kif=KifRecord.parse(texts.get(i));SavedRecord saved=SavedRecord.imported(kif);store.save(saved);
   KifuStats.Entry e=KifuStats.entry(store.read(saved.id));ok(e!=null,"archived copy is analysed "+i);KifuParser.Game g=e.game;String[] t=TRUTH[i];
   eq(g.black,t[0],"sente name "+i);eq(g.white,t[1],"gote name "+i);eq(g.moves,Integer.parseInt(t[2]),"moves "+i);eq(g.moves,saved.lastPly(),"moves agree with the importer "+i);
   eq(g.outcome,outcomeOf(t[3]),"winner "+i);eq(g.reason,t[4],"reason "+i);
  }
  String quest=Files.readString(fixtures.resolve("shogi_quest_79.kif"),StandardCharsets.UTF_8);SavedRecord questRecord=SavedRecord.imported(KifRecord.parse(quest));store.save(questRecord);
  KifuParser.Game q=KifuStats.entry(store.read(questRecord.id)).game;
  eq(q.outcome,KifuParser.BLACK_WIN,"Quest record without a result line: the importer's mate decides (79th move by sente)");eq(q.reason,"詰み","Quest mate reason");eq(q.service,"将棋クエスト","Quest service from 棋戦");eq(q.black,"ppap99(1715)","Quest sente");
  eq(KifuParser.parse(quest).outcome,KifuParser.UNKNOWN,"the text alone has no result");

  // Records the analysis must leave out: an in-app match and a record migrated without text.
  ShogiGame match=new ShogiGame();MatchJournal journal=new MatchJournal(match);ShogiGame.Move first=match.legal(1).get(0);String label=journal.label(match,first);match.apply(first,1);journal.moved(match,label);store.save(journal.record(match));
  store.save(new SavedRecord("legacy-0001","import","以前に取り込んだ棋譜","先手","後手","","",1L,0,Collections.singletonList(EvaluationHistory.key(new ShogiGame())),Collections.singletonList("開始局面"),Collections.singletonList(1)));
  List<SavedRecord> archive=new RecordStore(dir).list();eq(archive.size(),29,"archive holds copies, match and legacy record");
  int[] withoutText=new int[1];List<KifuStats.Entry> entries=KifuStats.entries(archive,withoutText);
  eq(entries.size(),27,"26 fixtures + Quest analysed");eq(withoutText[0],1,"legacy record without text reported, not analysed");
  ok(entries.stream().noneMatch(e->e.id.equals(journal.id)),"in-app match is not a copied record");

  // 2. Services and per-event groups.
  Map<String,String> service=new HashMap<>();for(KifuStats.Entry e:entries)service.put(e.game.black+"/"+e.game.white,e.game.service);
  eq(service.get("kento_k 三段/hayabusa_77 三段"),"将棋ウォーズ","Wars");eq(service.get("Kento24/hanabi24"),"将棋倶楽部24","Club 24");eq(service.get("kento_81/Dojo_Walker"),"81道場","81Dojo");
  eq(service.get("kento_q(1702)/kinoko_ou(1688)"),"将棋クエスト","Quest");eq(service.get("Kento_L/takeshi_r"),"lishogi","lishogi");eq(service.get("名人/挑戦者"),"","unknown service");

  // 3. Account names suggested from the records.
  List<Map.Entry<String,Integer>> names=KifuStats.candidateNames(entries);
  eq(names.get(0).getKey(),"kento_k","most frequent name first, rank removed");eq(names.get(0).getValue(),10,"kento_k games (kento_k2 is someone else)");
  Map<String,Integer> byName=new HashMap<>();for(Map.Entry<String,Integer> n:names)byName.put(n.getKey().toLowerCase(Locale.ROOT),n.getValue());
  eq(byName.get("kento24"),5,"Club 24 account");eq(byName.get("kento_q"),4,"Quest account, ratings removed");eq(byName.get("kento_l"),2,"case-insensitive lishogi account");eq(byName.get("kento_k2"),1,"no substring merge");

  // 4. The user's statistics.
  KifuStats s=KifuStats.compute(entries,ACCOUNTS,"");
  eq(s.records,27,"records analysed");eq(s.duplicates,0,"no duplicates yet");eq(s.mine.size(),24,"own games");eq(s.unmatched,3,"other people's games (pro, plain, Quest fixture)");eq(s.bothMatched,0,"none with both names");
  eq(s.all.wins,9,"wins");eq(s.all.losses,13,"losses");eq(s.all.draws,1,"draws");eq(s.all.other,1,"aborted");eq(KifuStats.percent(s.all.rate()),"40.9%","win rate = 9/22");
  eq(s.sente.wins+"-"+s.sente.losses+"-"+s.sente.draws+"-"+s.sente.other,"6-6-1-1","sente tally");eq(s.gote.wins+"-"+s.gote.losses+"-"+s.gote.draws+"-"+s.gote.other,"3-7-0-0","gote tally");
  eq(Arrays.toString(s.lossBuckets),"[0, 1, 3, 5, 3, 1, 0, 0]","moves of losses");eq(Arrays.toString(s.winBuckets),"[0, 3, 2, 2, 1, 1, 0, 0]","moves of wins");
  eq(s.lossMoves.count,13,"loss count");eq(s.lossMoves.min,57,"shortest loss");eq(s.lossMoves.median,91.0,"median loss");eq(s.winMoves.max,123,"longest win");
  eq(s.lossReasons.toString(),"{投了=10, 時間切れ=3}","loss reasons");eq(s.winReasons.toString(),"{投了=7, 時間切れ=1, 詰み=1}","win reasons");
  eq(s.rolling.length,22,"trend uses decided games");eq(s.cumulative[21],9/22.0,"cumulative ends at the win rate");eq(s.firstDate,"2026/08/18 21:03","first decided game");eq(s.lastDate,"2026/11/28 20:08","last decided game");
  KifuStats.Tally wars10=s.groups.get("将棋ウォーズ(10分切れ負け)");eq(wars10.games(),7,"Wars 10 min games");eq(wars10.wins+"-"+wars10.losses,"3-4","Wars 10 min");
  eq(s.groups.keySet().iterator().next(),"将棋ウォーズ(10分切れ負け)","largest group first");eq(s.groups.get("Shogi Quest").games(),4,"Quest group");
  eq(s.mine.get(0).game.dateText,"2026/11/28 20:08","newest own game first");eq(s.listed.size(),27,"list holds every record");

  // 4b. Form, streaks, 貯金, months, time of day, weekday, opponent strength, openings and the takeaways
  // (expected values worked out from the fixture headers and TRUTH, not from KifuStats).
  StringBuilder form=new StringBuilder();for(KifuStats.Mine m:s.recent)form.append(m.result==KifuStats.WIN?'W':m.result==KifuStats.LOSS?'L':m.result==KifuStats.DRAW?'D':'O');
  eq(form.toString(),"LLWWDWWWLLLLWLWWWOLL","last 20 own games, oldest first");
  eq(Arrays.toString(s.balance),"[-1, -2, -3, -4, -5, -6, -5, -4, -3, -2, -1, -2, -3, -4, -5, -4, -5, -4, -3, -2, -3, -4]","running wins minus losses");
  eq(s.streak,-2,"two losses in a row now");eq(s.longestWins,3,"longest winning run (a draw ends a run)");eq(s.longestLosses,6,"longest losing run");
  eq(s.last.wins+"-"+s.last.losses,"4-6","last 10 decided games");
  eq(tallies(s.months),"{2026/08=0-3-0-0, 2026/09=3-3-1-0, 2026/10=3-4-0-0, 2026/11=3-3-0-1}","per month");eq(s.undated,0,"every own game is dated");
  eq(tallies(s.timeBands),"[1-4-0-0, 2-0-0-0, 3-9-1-1, 3-0-0-0]","朝 昼 夜 深夜");eq(s.untimed,0,"every own game has a time");
  eq(tallies(s.weekdays),"[1-2-0-0, 1-3-0-0, 1-3-1-0, 2-1-0-0, 0-0-0-1, 1-3-0-0, 3-1-0-0]","Monday … Sunday");
  eq(tallies(s.strength),"[0-1-0-0, 4-6-0-0, 2-1-0-0]","格上 同格 格下 (Wars ranks, Quest ratings)");eq(s.compared,14,"games with comparable decorations");
  eq(tallies(s.openings),"{四間飛車=3-3-0-0, 居飛車=0-2-0-0, 三間飛車=1-0-0-0, 向かい飛車=0-1-0-0}","openings, most played first");
  eq(String.join("\n",s.insights()),String.join("\n",
   "直近10局は4勝6敗（40.0%）で、通算の勝率（40.9%）とほぼ同じです。",
   "いま2連敗中です（最長連勝3・最長連敗6）。",
   "先手の勝率（50.0%）が後手（30.0%）より20.0ポイント高いです。",
   "負けた将棋は81〜100手が最も多く、5局です。",
   "負け方は投了が10局（77%）、時間切れが3局（23%）です。",
   "相手の段級・レートとの比較では、格上に0勝1敗、同格に4勝6敗、格下に2勝1敗です。",
   "勝率が最も高い時間帯は深夜（23〜5時）の100.0%です。",
   "指し手から判定した自分の戦法は居飛車が最も多く19局、勝率35.3%です。",
   "相手の戦法では、三間飛車を相手にした勝率が最も低く0.0%（0勝3敗）です。",
   "棋譜に記載の戦型では四間飛車が最も多く6局、勝率50.0%です。"),"takeaways");
  // 戦型 judged from the moves (expected values from tests' python-shogi replay of the same KIF texts).
  eq(s.styled+"/"+s.unstyled,"24/0","every own game judged");
  eq(tallies(s.forms),"[5-7-1-1, 1-4-0-0, 2-1-0-0, 1-1-0-0]","相居飛車, 対抗形 (居飛車 / 振り飛車 side), 相振り飛車");
  eq(tallies(s.myStyles),"[6-11-1-1, 1-0-0-0, 2-0-0-0, 0-2-0-0, 0-0-0-0]","own strategy");
  eq(tallies(s.opponentStyles),"[7-8-1-1, 0-2-0-0, 2-0-0-0, 0-3-0-0, 0-0-0-0]","opponent strategy");
  eq(tallies(s.kinds),"[0-0-0-0, 0-0-0-0, 0-0-0-0, 0-0-0-0, 5-7-1-1]","random-looking games are その他の相居飛車");
  eq(KifuStats.compute(entries,Collections.singletonList("kento_l"),"").insights().size(),0,"two games: nothing to say yet");
  // Decorations: kanji and digit ranks, 級, R ratings; a rank and a rating never compare.
  eq(Arrays.toString(KifuStats.strength("kento 初段")),"[2, 1]","初段");eq(Arrays.toString(KifuStats.strength("a 十二段")),"[2, 12]","十二");eq(Arrays.toString(KifuStats.strength("a 二十段")),"[2, 20]","二十");
  eq(Arrays.toString(KifuStats.strength("a 1級")),"[2, 0]","1級 just below 初段");eq(Arrays.toString(KifuStats.strength("a ３級")),"[2, -2]","full-width 3級");
  eq(Arrays.toString(KifuStats.strength("kento_81 R1650")),"[1, 1650]","R rating");eq(Arrays.toString(KifuStats.strength("ｋｅｎｔｏ＿ｑ（１７０２）")),"[1, 1702]","full-width rating");
  eq(KifuStats.strength("kento_k"),null,"no decoration");eq(KifuStats.strength("Kento24"),null,"digits in a name are not a rating");
  eq(KifuStats.compare(new int[]{2,3},new int[]{1,1700}),-1,"rank vs rating");eq(KifuStats.compare(new int[]{1,1700},new int[]{1,1799}),KifuStats.EQUAL,"99 points is 同格");eq(KifuStats.compare(new int[]{1,1700},new int[]{1,1600}),KifuStats.WEAKER,"100 points lower");
  eq(KifuStats.compare(new int[]{2,0},new int[]{2,1}),KifuStats.STRONGER,"初段 over 1級");
  eq(KifuStats.weekday(2026,9,2),2,"2026/09/02 is a Wednesday");eq(KifuStats.weekday(2000,2,29),1,"leap day 2000 is a Tuesday");eq(KifuStats.weekday(2026,12,6),6,"Sunday");
  eq(KifuStats.timeBand(4)+","+KifuStats.timeBand(5)+","+KifuStats.timeBand(11)+","+KifuStats.timeBand(17)+","+KifuStats.timeBand(23),"3,0,1,2,3","band edges");
  eq(KifuStats.percent(0.40909),"40.9%","rounding");eq(KifuStats.percent(0.12345),"12.3%","half up below");eq(KifuStats.percent(0.00125),"0.1%","half up");

  // 5. Filters by site and by event.
  KifuStats wars=KifuStats.compute(entries,ACCOUNTS,"site:将棋ウォーズ");eq(wars.mine.size(),10,"Wars games");eq(wars.all.wins+"-"+wars.all.losses,"4-6","Wars record");eq(wars.filteredOut,17,"others filtered");
  eq(wars.insights().get(0),"直近10局は4勝6敗（40.0%）で、通算の勝率（40.0%）とほぼ同じです。","takeaways follow the filter");
  KifuStats club=KifuStats.compute(entries,ACCOUNTS,"event:将棋倶楽部24 レーティング対局室");eq(club.all.wins+"-"+club.all.losses+"-"+club.all.draws+"-"+club.all.other,"1-2-1-1","Club 24 record");
  eq(KifuStats.compute(entries,ACCOUNTS,"site:サイト不明").listed.size(),2,"records without a known service");

  // 6. The same game copied again with another comment is a new archive record but one game.
  SavedRecord again=SavedRecord.imported(KifRecord.parse(texts.get(0)+"*感想：中盤で失敗\n"));ok(!again.id.equals(SavedRecord.imported(KifRecord.parse(texts.get(0))).id),"archive keeps both texts");store.save(again);
  List<KifuStats.Entry> withCopy=KifuStats.entries(store.list(),null);KifuStats d=KifuStats.compute(withCopy,ACCOUNTS,"");
  eq(withCopy.size(),28,"second copy read");eq(d.duplicates,1,"duplicate counted once");eq(d.records,27,"records unchanged");eq(d.all.losses,13,"losses unchanged");

  // 7. Names: decorations, width, case, marks; never a substring; both sides.
  ok(KifuParser.sameAccount("kento_k 三段","kento_k"),"rank removed");ok(!KifuParser.sameAccount("kento_k2 二段","kento_k"),"no substring");
  ok(KifuParser.sameAccount("▲ｋｅｎｔｏ＿ｑ（１７０２）","kento_q"),"full width, mark and rating");ok(KifuParser.sameAccount("Kento24","KENTO24"),"case");
  ok(KifuParser.sameAccount("kento_81 R1650","kento_81"),"R rating");ok(KifuParser.sameAccount("kento 五段","kento 五段"),"exact with rank");ok(!KifuParser.sameAccount("","kento"),"empty field");
  KifuStats both=KifuStats.compute(entries,Arrays.asList("kento_k","kento_k2"),"");eq(both.bothMatched,1,"both names in one game are left out");eq(both.mine.size(),9,"kento_k games without that one");
  eq(KifuStats.compute(entries,Collections.emptyList(),"").mine.size(),0,"no accounts, no own games");

  // 8. Result phrasings of other services and editors (metadata only, no legality needed).
  String head="手合割：平手\n先手：a\n後手：b\n";
  eq(KifuParser.parse(head+"1 ７六歩(77)\n2 ３四歩(33)\nまで2手で後手の勝ち\n").outcome,KifuParser.WHITE_WIN,"summary line alone");
  eq(KifuParser.parse(head+"1 ７六歩(77)\n2 投了\n").outcome,KifuParser.BLACK_WIN,"terminal on even number: gote resigned");
  eq(KifuParser.parse(head+"1 ７六歩(77)\n2 ３四歩(33)\n3 反則負け\n").outcome,KifuParser.WHITE_WIN,"illegal move loses");
  eq(KifuParser.parse(head+"1 ７六歩(77)\n2 入玉勝ち\n").outcome,KifuParser.WHITE_WIN,"declaration wins");
  eq(KifuParser.parse(head+"1 ７六歩(77)\n2 持将棋\n").outcome,KifuParser.DRAW,"impasse draw");
  eq(KifuParser.parse(head+"1 ７六歩(77)\nまで1手で詰み\n").outcome,KifuParser.BLACK_WIN,"まで…詰み: last mover wins");
  KifuParser.Game made=KifuParser.parse(head+"1 ７六歩(77)\n2 投了\nまで1手で後手の反則勝ち\n");eq(made.outcome,KifuParser.WHITE_WIN,"summary line wins over the terminal entry");eq(made.reason,"投了","terminal keeps the reason");
  eq(KifuParser.parse(head+"1 ７六歩(77)\nまで1手で時間切れにより先手の勝ち\n").reason,"時間切れ","reason from summary words");
  eq(KifuParser.parse(head+"1 ７六歩(77)\n2 ３四歩(33)\n変化：2手\n2 ８四歩(83)\n3 投了\n").outcome,KifuParser.UNKNOWN,"variations ignored");
  KifuParser.Game dated=KifuParser.parse("開始日時：2026/08/18(火) 21:03:11\n終了日時：2026/08/18(火) 21:40:00\n"+head+"1 ７六歩(77)\n");eq(dated.dateKey,20260818210311L,"weekday in date");
  eq(KifuParser.parse("終了日時：2026年5月3日\n"+head+"1 ７六歩(77)\n").dateKey,20260503000000L,"end date fallback, kanji date");
  ok(KifuParser.parse("ordinary text")==null,"no game");
  eq(KifuParser.parse("先手：ｋｅｎｔｏ　三段\n後手：b\n1 ７六歩(77)\n").black,"kento 三段","NFKC names");

  // 9. 戦型 from the moves: real openings (tests/fixtures/opening_games.txt, legal by python-shogi).
  List<String> openings=new ArrayList<>();
  for(String part:Files.readString(fixtures.resolve("opening_games.txt"),StandardCharsets.UTF_8).split("=====\n"))if(!part.trim().isEmpty())openings.add(part);
  eq(openings.size(),12,"opening fixture games");
  String[] judged={"居飛車|居飛車|横歩取り","居飛車|居飛車|角換わり","居飛車|居飛車|相掛かり","居飛車|居飛車|矢倉","四間飛車|居飛車|-","居飛車|中飛車|-",
   "三間飛車|居飛車|-","向かい飛車|三間飛車|-","居飛車|四間飛車|-","三間飛車|居飛車|-","居飛車|居飛車|その他の相居飛車","none"};
  File openingDir=Files.createTempDirectory("openings").toFile();RecordStore openingStore=new RecordStore(openingDir);
  for(int i=0;i<openings.size();i++){
   SavedRecord r=SavedRecord.imported(KifRecord.parse(openings.get(i)));openingStore.save(r);KifuOpening o=KifuStats.entry(openingStore.read(r.id)).opening;
   eq(o==null?"none":KifuOpening.STYLES[o.black]+"|"+KifuOpening.STYLES[o.white]+"|"+(o.kind<0?"-":KifuOpening.KINDS[o.kind]),judged[i],"opening "+i);
  }
  List<KifuStats.Entry> openingEntries=KifuStats.entries(openingStore.list(),null);List<String> me=Collections.singletonList("kento_s");
  KifuStats o=KifuStats.compute(openingEntries,me,"");
  eq(o.mine.size(),12,"kento_s games");eq(o.styled+"/"+o.unstyled,"11/1","the 15-move game is not judged");
  eq(tallies(o.forms),"[4-1-0-0, 0-2-0-0, 2-1-0-0, 0-1-0-0]","formations");
  eq(tallies(o.myStyles),"[4-3-0-0, 0-0-0-0, 2-0-0-0, 0-1-0-0, 0-1-0-0]","own strategy: 4→3 counts as 三間飛車 (longest on the 7筋)");
  eq(tallies(o.opponentStyles),"[6-2-0-0, 0-1-0-0, 0-0-0-0, 0-2-0-0, 0-0-0-0]","opponent strategy");
  eq(tallies(o.kinds),"[1-0-0-0, 0-1-0-0, 1-0-0-0, 1-0-0-0, 1-0-0-0]","相居飛車 kinds");
  ok(o.insights().contains("指し手から判定した自分の戦法は居飛車が最も多く7局、勝率57.1%です。"),"strategy takeaway");
  KifuStats shiken=KifuStats.compute(openingEntries,me,"style:四間飛車");eq(shiken.all.wins+"-"+shiken.all.losses,"2-0","own 四間飛車 (sente and gote)");eq(shiken.listed.size(),2,"listed");eq(shiken.filteredOut,10,"others filtered");
  eq(KifuStats.compute(openingEntries,me,"versus:三間飛車").all.losses,2,"against 三間飛車");eq(KifuStats.compute(openingEntries,me,"form:相居飛車").all.wins,4,"相居飛車");
  eq(KifuStats.compute(openingEntries,me,"kind:矢倉").mine.size(),1,"矢倉");eq(KifuStats.compute(openingEntries,Collections.emptyList(),"style:居飛車").listed.size(),0,"style filters need the user's side");
  eq(KifuStats.filterLabel("style:四間飛車")+"/"+KifuStats.filterLabel("versus:居飛車")+"/"+KifuStats.filterLabel("kind:矢倉"),"自分が四間飛車/相手が居飛車/矢倉","filter labels");
  // Only games from the standard start with at least 20 moves; malformed boards are not judged.
  List<String> start=Collections.nCopies(21,KifuOpening.START+" -");eq(KifuOpening.of(start).black,KifuOpening.IBISHA,"no rook move: 居飛車");
  eq(KifuOpening.of(start.subList(0,20)),null,"19 moves");eq(KifuOpening.of(Collections.nCopies(21,"4k4/9/9/9/9/9/9/9/4K4 -")),null,"not the standard start");
  ArrayList<String> broken=new ArrayList<>(start);broken.set(5,"lnsgkgsnl/1r5b1/9 -");eq(KifuOpening.of(broken),null,"malformed board");
  eq(new KifuOpening(0,2,-1).describe()+"/"+new KifuOpening(4,3,-1).describe(),"先手 居飛車・後手 四間飛車（対抗形）/先手 向かい飛車・後手 三間飛車（相振り飛車）","describe: 対抗形 and 相振り飛車");
  eq(new KifuOpening(0,0,KifuOpening.KAKUGAWARI).describe()+"/"+new KifuOpening(0,0,KifuOpening.OTHER).describe(),"角換わり（相居飛車）/その他の相居飛車","describe: 相居飛車 kinds");
  eq(Arrays.toString(KifuOpening.grid("+R8/9/9/9/9/9/9/9/8p")).replace("null","."),"[+R"+", .".repeat(79)+", p]","promoted piece and file order");

  System.out.println("PASS record analysis: "+checks+" assertions; "+s.mine.size()+" own games, "+s.all.wins+" wins, "+s.all.losses+" losses");
 }
}
