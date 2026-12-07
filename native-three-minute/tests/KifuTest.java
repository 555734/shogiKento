package com.presentsoft.shogi3minutes;
import java.io.*;import java.nio.charset.*;import java.util.*;import java.util.zip.*;
/** Record import, metadata, result direction, account matching, statistics and storage. */
public final class KifuTest {
 static int n;static void ok(boolean b,String s){n++;if(!b)throw new AssertionError(s);}
 static KifuParser.Game one(String text){KifuParser.Batch b=KifuParser.parseAll(text);ok(b.games.size()==1,"exactly one game: "+b.games.size()+" in\n"+text);return b.games.get(0);}

 static final String WARS=String.join("\n",
  "開始日時：2024/03/10 21:05:12",
  "棋戦：将棋ウォーズ(10分切れ負け)",
  "持ち時間：10分切れ負け",
  "手合割：平手",
  "先手：kento_k 三段",
  "後手：rival01 三段",
  "手数----指手---------消費時間--",
  "   1 ７六歩(77)   ( 0:01/00:00:01)",
  "   2 ３四歩(33)   ( 0:02/00:00:02)",
  "   3 ２六歩(27)   ( 0:01/00:00:02)",
  "   4 ４四歩(43)   ( 0:03/00:00:05)",
  "   5 投了   ( 0:05/00:00:07)",
  "まで4手で後手の勝ち","");
 static final String CLUB24=String.join("\r\n",
  "# ---- Kifu for Windows V7 V7.50 棋譜ファイル ----",
  "開始日時：2024/03/11(月) 10:00:00",
  "棋戦：レーティング対局室(早指し2)",
  "場所：将棋倶楽部24",
  "手合割：平手　　",
  "先手：Rival24",
  "後手：Kento24",
  "手数----指手---------消費時間--",
  "   1 ７六歩(77)   ( 0:03/00:00:03)",
  "   2 ８四歩(83)   ( 0:01/00:00:01)",
  "   3 ６八銀(79)   ( 0:01/00:00:04)",
  "   4 同　歩(83)   ( 0:01/00:00:02)+",
  "   5 切れ負け   ( 0:30/00:00:34)",
  "まで4手で後手の勝ち","");
 static final String DOJO81_CSA=String.join("\n",
  "V2.2","N+kento_81","N-opp81","$EVENT:81Dojo R対局","$START_TIME:2024/03/12 09:00:00","$TIME_LIMIT:00:15+60",
  "PI","+","+7776FU","T3","-3334FU","T2","+8822UM","T5","%TORYO","");
 static final String QUEST_CSA=String.join("\n",
  "V2.2","N+opp_q","N-Kento_Q","$EVENT:将棋クエスト 2分切れ負け","$START_TIME:2024/03/13 12:00:00","PI","+","+2726FU,T1","-8384FU,T1","%TIME_UP","");
 static final String LISHOGI=String.join("\n",
  "#KIF version=2.0 encoding=UTF-8","開始日時：2024/03/14","場所：lishogi.org","先手：opp_li (1500)","後手：kento_li (1600)",
  "手数----指手---------消費時間--","1 ７六歩(77)","2 ３四歩(33)","3 詰み","まで2手で後手の勝ち","","変化：2手","2 ８四歩(83)","3 ２六歩(27)","4 ８五歩(84)","");
 static final String HANDICAP_KI2=String.join("\n",
  "開始日時：2024年3月15日","手合割：香落ち","上手：kento_k","下手：student","","△３四歩 ▲７六歩 △４四歩","まで3手で上手の勝ち","");

 public static void main(String[] args)throws Exception{
  // ---- each service's record
  KifuParser.Game g=one(WARS);
  ok(g.format==KifuParser.Format.KIF&&g.black.equals("kento_k 三段")&&g.white.equals("rival01 三段"),"wars players");
  ok(g.moves==4&&g.outcome==KifuParser.WHITE_WIN&&g.reason.equals("投了"),"wars: sente resigns at move 5 -> gote wins in 4 moves");
  ok(g.service.equals("将棋ウォーズ")&&g.event.equals("将棋ウォーズ(10分切れ負け)")&&g.timeControl.equals("10分切れ負け"),"wars metadata");
  ok(g.dateKey==20240310210512L&&g.dateText.equals("2024/03/10 21:05"),"wars date "+g.dateKey);
  g=one(CLUB24);
  ok(g.moves==4&&g.outcome==KifuParser.WHITE_WIN&&g.reason.equals("時間切れ"),"24: time loss of side to move with まで line");
  ok(g.service.equals("将棋倶楽部24")&&g.dateKey==20240311100000L&&!g.handicap,"24 metadata, weekday in date, full-width spaces after 平手");
  g=one(DOJO81_CSA);
  ok(g.format==KifuParser.Format.CSA&&g.black.equals("kento_81")&&g.moves==3&&g.outcome==KifuParser.BLACK_WIN&&g.reason.equals("投了"),"81 CSA: gote to move resigns");
  ok(g.service.equals("81道場")&&g.timeControl.equals("00:15+60")&&g.dateKey==20240312090000L,"81 CSA metadata");
  g=one(QUEST_CSA);
  ok(g.moves==2&&g.outcome==KifuParser.WHITE_WIN&&g.reason.equals("時間切れ")&&g.service.equals("将棋クエスト"),"quest CSA: comma statements, sente to move times out");
  g=one(LISHOGI);
  ok(g.moves==2&&g.outcome==KifuParser.WHITE_WIN&&g.reason.equals("詰み")&&g.service.equals("lishogi"),"lishogi: variation ignored, mate");
  ok(g.dateText.equals("2024/03/14"),"date without time");
  g=one(HANDICAP_KI2);
  ok(g.format==KifuParser.Format.KI2&&g.handicap&&g.firstMover==KifuParser.WHITE&&g.moves==3,"handicap KI2: 上手 moves first");
  ok(g.white.equals("kento_k")&&g.black.equals("student")&&g.outcome==KifuParser.WHITE_WIN&&g.reason.equals("投了"),"handicap KI2 result");
  ok(g.sideName(KifuParser.WHITE).equals("上手")&&g.dateKey==20240315000000L,"handicap naming and kanji date");

  // ---- result phrasing without terminal entries
  String head="先手：a\n後手：b\n手数----指手---------消費時間--\n";
  StringBuilder moves=new StringBuilder();for(int i=1;i<=77;i++)moves.append(i).append(" ７六歩(77)\n");
  g=one(head+moves+"まで77手で詰み\n");ok(g.moves==77&&g.outcome==KifuParser.BLACK_WIN&&g.reason.equals("詰み"),"まで77手で詰み -> mover of move 77 wins");
  g=one(head+moves+"78 詰み\n");ok(g.outcome==KifuParser.BLACK_WIN&&g.reason.equals("詰み"),"terminal 詰み at 78 -> gote mated");
  g=one(head+moves+"まで77手で後手の反則負け\n");ok(g.outcome==KifuParser.BLACK_WIN&&g.reason.equals("反則"),"named illegal loss");
  g=one(head+moves+"まで77手で時間切れにより先手の勝ち\n");ok(g.outcome==KifuParser.BLACK_WIN&&g.reason.equals("時間切れ"),"time win phrasing");
  g=one(head+moves+"78 反則勝ち\n");ok(g.outcome==KifuParser.WHITE_WIN&&g.reason.equals("反則"),"反則勝ち belongs to side to move");
  g=one(head+moves+"78 入玉勝ち\n");ok(g.outcome==KifuParser.WHITE_WIN&&g.reason.equals("入玉宣言"),"declaration win");
  g=one(head+moves+"78 千日手\nまで77手で千日手\n");ok(g.outcome==KifuParser.DRAW&&g.reason.equals("千日手"),"repetition draw");
  g=one(head+moves+"78 持将棋\n");ok(g.outcome==KifuParser.DRAW&&g.reason.equals("持将棋"),"impasse draw");
  g=one(head+moves+"78 中断\nまで77手で中断\n");ok(g.outcome==KifuParser.ABORTED&&g.reason.equals("中断"),"aborted");
  g=one(head+moves);ok(g.outcome==KifuParser.UNKNOWN&&g.reason.equals("結果記載なし")&&g.moves==77,"no result is not invented");
  g=one("後手：b\n先手：a\n後手番\n手数----指手---------消費時間--\n31 ３四歩(33)\n32 ７六歩(77)\n33 投了\n");
  ok(g.moves==32&&g.firstMover==KifuParser.WHITE&&g.outcome==KifuParser.BLACK_WIN,"position start: gote to move at 31, gote resigns at 33");
  g=one("V2.2\nN+alice\nN-bob\nPI\n+\n+7776FU\n-3334FU\n'summary:time up:alice win:bob lose\n");
  ok(g.outcome==KifuParser.BLACK_WIN&&g.reason.equals("時間切れ"),"floodgate summary fallback");
  g=one("V2.2\nN+alice\nN-bob\nPI82HI22KA\n-\n-3334FU\n+7776FU\n%+ILLEGAL_ACTION\n");
  ok(g.handicap&&g.firstMover==KifuParser.WHITE&&g.outcome==KifuParser.WHITE_WIN&&g.reason.equals("反則"),"CSA handicap and illegal action");

  // ---- several games in one paste, including headerless KIF
  KifuParser.Batch batch=KifuParser.parseAll(WARS+"\n"+CLUB24+"\n"+DOJO81_CSA+"/\n"+QUEST_CSA+LISHOGI+"\n"+HANDICAP_KI2+"\nこれは棋譜ではない文章です\n");
  ok(batch.games.size()==6,"six games split from one paste: "+batch.games.size());
  batch=KifuParser.parseAll("手数----指手---------消費時間--\n1 ７六歩(77)\n2 投了\n手数----指手---------消費時間--\n1 ２六歩(27)\n2 ８四歩(83)\n3 投了\n");
  ok(batch.games.size()==2&&batch.games.get(1).moves==2&&batch.games.get(1).outcome==KifuParser.WHITE_WIN,"headerless consecutive KIF games split at move 1");
  ok(KifuParser.parseAll("ただのメモ\n7六歩が良かった").games.isEmpty()&&KifuParser.parseAll("ただのメモ").rejected==1,"non-record text rejected and counted");

  // ---- encodings and archives
  byte[] sjis=CLUB24.getBytes(Charset.forName("windows-31j"));
  ok(KifuParser.decode(sjis).equals(CLUB24),"Shift_JIS .kif decoded");
  byte[] bom=("﻿"+WARS).getBytes(StandardCharsets.UTF_8);ok(one(KifuParser.decode(bom)).moves==4,"UTF-8 BOM");
  ByteArrayOutputStream zipBytes=new ByteArrayOutputStream();
  try(ZipOutputStream z=new ZipOutputStream(zipBytes)){z.putNextEntry(new ZipEntry("a.kif"));z.write(sjis);z.closeEntry();z.putNextEntry(new ZipEntry("b.csa"));z.write(DOJO81_CSA.getBytes(StandardCharsets.UTF_8));z.closeEntry();z.putNextEntry(new ZipEntry("readme.png"));z.write(new byte[]{1,2,3});z.closeEntry();}
  ok(KifuParser.isZip(zipBytes.toByteArray()),"zip detected");List<String> files=KifuParser.unzip(zipBytes.toByteArray());
  ok(files.size()==2&&files.get(0).equals(CLUB24),"zip record files decoded, others skipped");

  // ---- account names
  ok(KifuParser.sameAccount("kento_k 三段","kento_k")&&KifuParser.sameAccount("KENTO_K","kento_k")&&KifuParser.sameAccount("▲kento_k(三段)","kento_k"),"rank and case ignored");
  ok(KifuParser.sameAccount("ｋｅｎｔｏ＿ｋ（R1800）","kento_k")&&KifuParser.sameAccount("kento_k 1500","kento_k ")&&KifuParser.sameAccount("kento_li (1600)","kento_li"),"full-width and rating ignored");
  ok(!KifuParser.sameAccount("kento_k2","kento_k")&&!KifuParser.sameAccount("xkento_k","kento_k")&&!KifuParser.sameAccount("kento","kento_k")&&!KifuParser.sameAccount("","kento_k"),"no substring false positives");
  ok(KifuParser.sameAccount("山田 太郎","山田 太郎")&&!KifuParser.sameAccount("山田 太郎","山田 花子"),"names with spaces match whole");

  // ---- library and statistics
  File file=File.createTempFile("kifu",".bin");file.delete();
  KifuLibrary lib=new KifuLibrary(file);
  KifuLibrary.AddResult added=lib.add(WARS+CLUB24+DOJO81_CSA+"/\n"+QUEST_CSA+LISHOGI+HANDICAP_KI2,1000);
  ok(added.added==6&&added.duplicates==0,"six imported");
  added=lib.add(WARS+"\n"+CLUB24,2000);ok(added.added==0&&added.duplicates==2&&lib.size()==6,"duplicates skipped");
  StringBuilder extra=new StringBuilder();
  for(int i=0;i<30;i++){boolean iWin=i%3!=0;boolean black=i%2==0;int count=30+i*5;
   extra.append("開始日時：2024/04/").append(String.format("%02d",1+i%28)).append(" 10:").append(String.format("%02d",i)).append(":00\n棋戦：将棋ウォーズ(3分切れ負け)\n手合割：平手\n");
   extra.append(black?"先手：kento_k 二段\n後手：opp"+i+" 二段\n":"先手：opp"+i+" 二段\n後手：kento_k 二段\n").append("手数----指手---------消費時間--\n");
   for(int k=1;k<=count;k++)extra.append(k).append(" ７六歩(77)\n");
   int winner=iWin==black?1:-1;
   extra.append("まで").append(count).append("手で").append(winner==1?"先手":"後手").append("の勝ち\n");}
  added=lib.add(extra.toString(),3000);ok(added.added==30,"30 generated wars games");
  List<String> me=Arrays.asList("kento_k","kento24","kento_81","kento_q","kento_li");
  KifuStats s=KifuStats.compute(lib.entries(),me,"");
  ok(s.imported==36&&s.mine.size()==36&&s.unmatched==0,"all games are mine with five accounts");
  // fixed: wars loss(black), 24 win(white), 81 win(black), quest win(white), lishogi win(white), handicap win(上手) ; generated 20 wins 10 losses
  ok(s.all.wins==25&&s.all.losses==11&&s.all.draws==0,"overall W/L "+s.all.wins+"/"+s.all.losses);
  ok(Math.abs(s.all.rate()-25/36.0)<1e-9,"win rate excludes nothing here");
  ok(s.sente.games()+s.gote.games()==35&&s.uwate.wins==1,"handicap separated from sente/gote");
  ok(s.sente.wins==10+1&&s.sente.losses==5+1&&s.gote.wins==10+3&&s.gote.losses==5,"sente/gote tallies "+s.sente.wins+"-"+s.sente.losses+" / "+s.gote.wins+"-"+s.gote.losses);
  int lossTotal=0;for(int b:s.lossBuckets)lossTotal+=b;ok(lossTotal==11&&s.lossBuckets[0]==2&&s.lossBuckets[7]==1,"losses bucketed by move count");
  ok(s.lossMoves.count==11&&s.lossMoves.min==4,"shortest loss is the 4-move wars game");
  ok(s.lossReasons.keySet().iterator().next().equals("投了")&&s.winReasons.containsKey("時間切れ")&&s.winReasons.containsKey("詰み"),"reasons");
  ok(s.groups.keySet().iterator().next().equals("将棋ウォーズ(3分切れ負け)")&&s.groups.get("将棋ウォーズ(3分切れ負け)").games()==30,"per event table");
  ok(s.rolling.length==36&&Math.abs(s.cumulative[35]-25/36.0)<1e-9,"trend arrays");
  ok(s.mine.get(0).game.dateKey>=s.mine.get(s.mine.size()-1).game.dateKey,"newest first");
  KifuStats only=KifuStats.compute(lib.entries(),Collections.singletonList("kento_k"),"");
  ok(only.mine.size()==32&&only.unmatched==4,"single account counts only its games");
  KifuStats filtered=KifuStats.compute(lib.entries(),me,"site:将棋クエスト");ok(filtered.mine.size()==1&&filtered.filteredOut==35,"site filter");
  ok(KifuStats.compute(lib.entries(),Arrays.asList("kento_k","rival01"),"").bothMatched==1,"both sides mine excluded");
  List<Map.Entry<String,Integer>> names=KifuStats.candidateNames(lib.entries());
  ok(names.get(0).getKey().equals("kento_k")&&names.get(0).getValue()==32,"most frequent player suggested as own account: "+names.get(0));
  ok(KifuStats.displayBase("Kento24 R1500").equals("Kento24"),"suggested name keeps case");

  lib.save();KifuLibrary again=new KifuLibrary(file);again.load();
  ok(again.size()==36&&KifuStats.compute(again.entries(),me,"").all.wins==25,"library survives save/load");
  ok(again.add(WARS,4000).duplicates==1,"duplicates detected after reload");
  KifuLibrary.Entry first=again.entries().get(0);ok(again.remove(first)&&again.size()==35&&again.add(first.text,5000).added==1,"remove then re-add");
  again.clear();again.save();KifuLibrary empty=new KifuLibrary(file);empty.load();ok(empty.size()==0,"clear persists");
  file.delete();new File(file.getPath()+".tmp").delete();
  System.out.println("PASS kifu import and statistics: "+n+" assertions");
 }
}
