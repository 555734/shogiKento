package com.presentsoft.shogi3minutes;

import java.util.*;

/**
 * 戦型 of a copied record, judged from its moves (the archive keeps every position). iOS has the same
 * rules in KifuOpening (KifuAnalysis.swift); tests/fixtures/opening_games.txt holds real openings.
 *
 * Only games from the standard start position with at least MIN_PLIES moves are judged.
 * <ul>
 * <li>振り飛車: within the first ROOK_PLIES moves, before any rook is captured, the side's rook stands on
 * its own second rank (▲8段目 / △2段目) on the 5〜8筋 (△5〜2筋). Its kind is the file of those where the
 * rook stood longest in its own camp (▲6〜9段目 / △1〜4段目) during those moves; a tie goes to the file
 * held last. ▲5・6・7・8筋 (△5・4・3・2筋) = 中飛車・四間飛車・三間飛車・向かい飛車. Otherwise 居飛車.</li>
 * <li>相居飛車 (both 居飛車): the first of these within SHAPE_PLIES moves — 横歩取り (▲飛 takes the
 * pawn on 3四, or △飛 the pawn on 7六), 相掛かり (▲飛 on 2四 with the ▲7七 pawn unmoved, or △飛 on 8六
 * with the △3三 pawn unmoved), 角換わり (both sides hold a bishop), 矢倉 (▲銀7七・金7八 and a gold or
 * silver on 6七, or △銀3三・金3二 and a gold or silver on 4三); none of them: その他.</li>
 * </ul>
 */
final class KifuOpening {
 static final String START="lnsgkgsnl/1r5b1/ppppppppp/9/9/9/PPPPPPPPP/1B5R1/LNSGKGSNL";
 static final int MIN_PLIES=20,ROOK_PLIES=30,SHAPE_PLIES=40;
 /** Strategy of one side. */
 static final int IBISHA=0;
 static final String[] STYLES={"居飛車","中飛車","四間飛車","三間飛車","向かい飛車"};
 /** 相居飛車 kinds, in the order they are tested. */
 static final int YOKOFU=0,AIGAKARI=1,KAKUGAWARI=2,YAGURA=3,OTHER=4;
 static final String[] KINDS={"横歩取り","相掛かり","角換わり","矢倉","その他の相居飛車"};

 /** Strategy of sente and gote (index of STYLES), and the 相居飛車 kind or -1. */
 final int black,white,kind;
 KifuOpening(int black,int white,int kind){this.black=black;this.white=white;this.kind=kind;}
 int style(int side){return side==KifuParser.BLACK?black:white;}
 /** "先手 居飛車・後手 四間飛車（対抗形）", or the 相居飛車 kind ("角換わり（相居飛車）", "その他の相居飛車"). */
 String describe(){
  if(kind==OTHER)return KINDS[kind];
  if(kind>=0)return KINDS[kind]+"（相居飛車）";
  return "先手 "+STYLES[black]+"・後手 "+STYLES[white]+"（"+(black!=IBISHA&&white!=IBISHA?"相振り飛車":"対抗形")+"）";
 }

 /** The opening of a game from its positions (SFEN board field and SFEN hands of each), or null. */
 static KifuOpening of(List<String> boards,List<String> hands){
  if(boards==null||hands==null||boards.isEmpty()||boards.size()!=hands.size()||!START.equals(boards.get(0)))return null;
  int plies=boards.size()-1;if(plies<MIN_PLIES)return null;
  int[][] count=new int[2][10],last=new int[2][10];boolean[] swung=new boolean[2];
  for(int i=0;i<=Math.min(plies,ROOK_PLIES);i++){
   String[] g=grid(boards.get(i));if(g==null)return null;
   int sente=-1,gote=-1,nSente=0,nGote=0;
   for(int k=0;k<81;k++){String p=g[k];if(p==null)continue;if(p.equals("R")||p.equals("+R")){nSente++;sente=k;}else if(p.equals("r")||p.equals("+r")){nGote++;gote=k;}}
   if(nSente!=1||nGote!=1)break;
   if(g[sente].equals("R")){int f=file(sente),r=rank(sente);if(r>=6){count[0][f]++;last[0][f]=i;}if(r==8&&f>=5&&f<=8)swung[0]=true;}
   if(g[gote].equals("r")){int f=file(gote),r=rank(gote);if(r<=4){count[1][f]++;last[1][f]=i;}if(r==2&&f>=2&&f<=5)swung[1]=true;}
  }
  int[] style=new int[2];
  for(int side=0;side<2;side++){
   if(!swung[side])continue;int best=-1;
   for(int f=side==0?5:2;f<=(side==0?8:5);f++)if(best<0||count[side][f]>count[side][best]||count[side][f]==count[side][best]&&last[side][f]>last[side][best])best=f;
   style[side]=side==0?best-4:6-best;
  }
  int kind=-1;
  if(style[0]==IBISHA&&style[1]==IBISHA){
   kind=OTHER;String[] before=grid(boards.get(0));
   for(int i=1;i<=Math.min(plies,SHAPE_PLIES);i++){
    String[] g=grid(boards.get(i));if(g==null)return null;String h=hands.get(i);
    if(is(g,3,4,"R")&&is(before,3,4,"p")||is(g,7,6,"r")&&is(before,7,6,"P")){kind=YOKOFU;break;}
    if(is(g,2,4,"R")&&is(g,7,7,"P")||is(g,8,6,"r")&&is(g,3,3,"p")){kind=AIGAKARI;break;}
    if(h.indexOf('B')>=0&&h.indexOf('b')>=0){kind=KAKUGAWARI;break;}
    if(is(g,7,7,"S")&&is(g,7,8,"G")&&(is(g,6,7,"G")||is(g,6,7,"S"))||is(g,3,3,"s")&&is(g,3,2,"g")&&(is(g,4,3,"g")||is(g,4,3,"s"))){kind=YAGURA;break;}
    before=g;
   }
  }
  return new KifuOpening(style[0],style[1],kind);
 }
 /** The archive's positions: EvaluationHistory keys, "board hands". */
 static KifuOpening of(List<String> keys){
  if(keys==null)return null;ArrayList<String> boards=new ArrayList<>(),hands=new ArrayList<>();
  for(String k:keys){if(k==null)return null;String[] s=k.split(" ");if(s.length<2)return null;boards.add(s[0]);hands.add(s[1]);}
  return of(boards,hands);
 }
 private static boolean is(String[] g,int file,int rank,String piece){return piece.equals(g[(rank-1)*9+9-file]);}
 private static int file(int index){return 9-index%9;}
 private static int rank(int index){return index/9+1;}
 /** Squares of an SFEN board, index (rank-1)*9+(9-file); null for a malformed board. */
 static String[] grid(String board){
  String[] out=new String[81];String[] rows=board.split("/",-1);if(rows.length!=9)return null;
  for(int r=0;r<9;r++){
   int c=0;String row=rows[r];
   for(int i=0;i<row.length();i++){
    char ch=row.charAt(i);
    if(ch>='1'&&ch<='9'){c+=ch-'0';continue;}
    String piece=String.valueOf(ch);if(ch=='+'){if(i+1>=row.length())return null;piece="+"+row.charAt(++i);}
    if(c>=9)return null;out[r*9+c++]=piece;
   }
   if(c!=9)return null;
  }
  return out;
 }
}
