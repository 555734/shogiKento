package com.presentsoft.shogi3minutes;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.text.Normalizer;
import java.util.*;
import java.util.regex.*;

/**
 * Reads the metadata that shogi services write into a KIF record: players, start time, event, place,
 * time control, opening, number of moves and the result (a terminal entry such as 投了 and/or the
 * summary line "まで77手で先手の勝ち"). Used on the copied records kept in the archive, whose text
 * KifRecord has already normalized (NFKC). Pure Java, tested on the JVM; iOS has the same rules
 * in KifuAnalysis.swift.
 */
final class KifuParser {
 static final int BLACK=1,WHITE=-1;
 static final int UNKNOWN=0,BLACK_WIN=1,WHITE_WIN=2,DRAW=3,ABORTED=4;

 static final class Game {
  String black="",white="",event="",site="",timeControl="",opening="",dateText="";
  long dateKey;          // yyyyMMddHHmmss, 0 when the record has no date
  int moves;             // moves actually played (terminal entries such as 投了 are not moves)
  int outcome=UNKNOWN;
  String reason="";      // 投了 / 詰み / 時間切れ / 反則 / 入玉宣言 / 千日手 / 持将棋 / 中断 / 結果記載なし
  String service="";     // 将棋ウォーズ, 将棋倶楽部24, 81道場, 将棋クエスト, lishogi …
  String fingerprint=""; // the same game copied twice (other comments or spacing) has the same fingerprint
  private String[] names;
  int winnerSide(){return outcome==BLACK_WIN?BLACK:outcome==WHITE_WIN?WHITE:0;}
  /** {normalized black, base black, normalized white, base white} */
  String[] names(){if(names==null)names=new String[]{normalizeName(black),baseName(black),normalizeName(white),baseName(white)};return names;}
  String player(int side){return side==BLACK?black:white;}
  static String sideName(int side){return side==BLACK?"先手":"後手";}
  /** Group used for the per-event table: the 棋戦 line when present, else the service, else 棋戦不明. */
  String group(){return !event.isEmpty()?event:!service.isEmpty()?service:"棋戦不明";}
 }

 private static final Pattern MOVE=Pattern.compile("^(\\d+)\\s+(\\S.*)$");
 private static final Pattern TIME=Pattern.compile("\\s*\\(\\s*\\d+\\s*:.*$");
 private static final Pattern MADE=Pattern.compile("^まで\\s*(\\d+)\\s*手(.*)$");
 private static final Pattern MADE_SIDE=Pattern.compile("(先手|後手|下手|上手|▲|△|☗|☖)の?([^。、]*?)(勝ち|勝|負け|負)");
 private static final Pattern DATE=Pattern.compile("(\\d{4})\\s*[/\\-年.]\\s*(\\d{1,2})\\s*[/\\-月.]\\s*(\\d{1,2})(?:\\s*日)?(?:\\s*\\([^)]*\\))?(?:\\s*T?\\s*(\\d{1,2}):(\\d{2})(?::(\\d{2}))?)?");
 private static final String[] TERMINALS={"投了","中断","持将棋","千日手","詰み","切れ負け","時間切れ","反則勝ち","反則負け","入玉勝ち","宣言勝ち","不戦勝","不戦敗","トライ"};

 /** Metadata of one KIF record, or null when the text holds no game. */
 static Game parse(String text){
  if(text==null)return null;
  String normalized=Normalizer.normalize(text,Normalizer.Form.NFKC).replace("\r\n","\n").replace('\r','\n').replace("﻿","");
  Game g=new Game();StringBuilder moveKey=new StringBuilder(),header=new StringBuilder();
  int last=0,terminalNumber=0,madeMoves=-1;String terminal=null,madeRest=null,endDate=null;boolean body=false;
  for(String raw:normalized.split("\n")){
   String line=raw.trim();
   if(line.isEmpty()||line.startsWith("*")||line.startsWith("#")||line.startsWith("&"))continue;
   if(line.startsWith("変化"))break;   // the archive keeps main lines only
   Matcher made=MADE.matcher(line);
   if(made.matches()){madeMoves=Integer.parseInt(made.group(1));madeRest=made.group(2);body=true;continue;}
   Matcher m=MOVE.matcher(line);
   if(m.matches()){
    body=true;int n=Integer.parseInt(m.group(1));
    String token=TIME.matcher(m.group(2)).replaceFirst("").replaceAll("\\s+","");
    String end=terminal(token);
    if(end!=null){if(terminal==null){terminal=end;terminalNumber=n;}}
    else if(terminal==null){last=n;moveKey.append(token).append(',');}
    continue;
   }
   if(!body)header.append(line).append('\n');
   int colon=line.indexOf(':');if(colon<=0)continue;
   String key=line.substring(0,colon).trim(),value=line.substring(colon+1).trim();
   switch(key){
    case "先手":case "下手":if(g.black.isEmpty())g.black=value;break;
    case "後手":case "上手":if(g.white.isEmpty())g.white=value;break;
    case "開始日時":case "対局日":if(g.dateKey==0)date(g,value);break;
    case "終了日時":if(endDate==null)endDate=value;break;
    case "棋戦":if(g.event.isEmpty())g.event=value;break;
    case "場所":if(g.site.isEmpty())g.site=value;break;
    case "持ち時間":if(g.timeControl.isEmpty())g.timeControl=value;break;
    case "戦型":if(g.opening.isEmpty())g.opening=value;break;
    default:break;
   }
  }
  g.moves=last>0?last:Math.max(0,madeMoves);
  if(g.moves==0&&g.black.isEmpty()&&g.white.isEmpty())return null;
  // A terminal entry belongs to the side to move: in an even game 先手 plays the odd numbers.
  int terminalOutcome=UNKNOWN;String terminalReason=null;
  if(terminal!=null){
   int s=terminalNumber%2==1?BLACK:WHITE;
   switch(terminal){
    case "投了":terminalOutcome=loss(s);terminalReason="投了";break;
    case "詰み":terminalOutcome=loss(s);terminalReason="詰み";break;
    case "切れ負け":case "時間切れ":terminalOutcome=loss(s);terminalReason="時間切れ";break;
    case "反則負け":terminalOutcome=loss(s);terminalReason="反則";break;
    case "反則勝ち":terminalOutcome=win(s);terminalReason="反則";break;
    case "入玉勝ち":case "宣言勝ち":case "トライ":terminalOutcome=win(s);terminalReason="入玉宣言";break;
    case "不戦勝":terminalOutcome=win(s);terminalReason="不戦";break;
    case "不戦敗":terminalOutcome=loss(s);terminalReason="不戦";break;
    case "千日手":terminalOutcome=DRAW;terminalReason="千日手";break;
    case "持将棋":terminalOutcome=DRAW;terminalReason="持将棋";break;
    case "中断":terminalOutcome=ABORTED;terminalReason="中断";break;
    default:break;
   }
  }
  // The summary line names the winner directly and wins over the terminal entry.
  int madeOutcome=UNKNOWN;String madeReason=null;
  if(madeRest!=null){
   String r=madeRest;
   if(r.contains("千日手")){madeOutcome=DRAW;madeReason="千日手";}
   else if(r.contains("持将棋")){madeOutcome=DRAW;madeReason="持将棋";}
   else if(r.contains("引き分け")||r.contains("引分")){madeOutcome=DRAW;madeReason="引き分け";}
   else if(r.contains("中断")){madeOutcome=ABORTED;madeReason="中断";}
   else{
    Matcher m=MADE_SIDE.matcher(r);
    if(m.find()){int s=m.group(1).matches("先手|下手|▲|☗")?BLACK:WHITE;madeOutcome=m.group(3).startsWith("勝")?win(s):loss(s);madeReason=reasonWords(r);}
    else if(r.contains("詰")){int n=madeMoves>0?madeMoves:g.moves;if(n>0){madeOutcome=win(n%2==1?BLACK:WHITE);madeReason="詰み";}}
   }
  }
  g.outcome=madeOutcome!=UNKNOWN?madeOutcome:terminalOutcome;
  g.reason=terminalReason!=null?terminalReason:madeReason!=null?madeReason:"結果記載なし";
  if(g.dateKey==0&&endDate!=null)date(g,endDate);
  g.service=service(header.toString());
  g.fingerprint=digest(baseName(g.black)+"|"+baseName(g.white)+"|"+g.dateKey+"|"+moveKey+"|"+g.outcome);
  return g;
 }
 private static String reasonWords(String r){
  if(r.contains("切断")||r.contains("接続"))return "切断";
  if(r.contains("時間切れ")||r.contains("切れ負け")||r.contains("切れ"))return "時間切れ";
  if(r.contains("反則"))return "反則";
  if(r.contains("入玉")||r.contains("宣言"))return "入玉宣言";
  if(r.contains("詰"))return "詰み";
  if(r.contains("不戦"))return "不戦";
  return "投了";
 }
 private static String terminal(String token){for(String t:TERMINALS)if(token.startsWith(t))return t;return null;}
 static int win(int side){return side==BLACK?BLACK_WIN:WHITE_WIN;}
 static int loss(int side){return side==BLACK?WHITE_WIN:BLACK_WIN;}
 private static void date(Game g,String value){
  Matcher m=DATE.matcher(value);if(!m.find())return;
  int y=Integer.parseInt(m.group(1)),mo=Integer.parseInt(m.group(2)),d=Integer.parseInt(m.group(3));
  if(mo<1||mo>12||d<1||d>31)return;
  int h=m.group(4)==null?0:Integer.parseInt(m.group(4)),mi=m.group(5)==null?0:Integer.parseInt(m.group(5)),s=m.group(6)==null?0:Integer.parseInt(m.group(6));
  g.dateKey=((((y*100L+mo)*100+d)*100+h)*100+mi)*100+s;
  g.dateText=String.format(Locale.US,"%04d/%02d/%02d",y,mo,d)+(m.group(4)==null?"":String.format(Locale.US," %02d:%02d",h,mi));
 }
 /** Service named by the header lines (棋戦, 場所, comments), or "" when none is recognized. */
 static String service(String header){
  String s=header.toLowerCase(Locale.ROOT);
  if(s.contains("将棋ウォーズ")||s.contains("shogiwars")||s.contains("shogi wars")||s.contains("heroz"))return "将棋ウォーズ";
  if(s.contains("81dojo")||s.contains("81道場"))return "81道場";
  if(s.contains("倶楽部24")||s.contains("俱楽部24")||s.contains("shogidojo")||s.contains("shogi club 24")||s.contains("24将棋"))return "将棋倶楽部24";
  if(s.contains("将棋クエスト")||s.contains("shogiquest")||s.contains("shogi quest"))return "将棋クエスト";
  if(s.contains("lishogi"))return "lishogi";
  if(s.contains("きのあ")||s.contains("kinoa"))return "きのあ将棋";
  if(s.contains("ぴよ将棋")||s.contains("piyo"))return "ぴよ将棋";
  if(s.contains("floodgate"))return "floodgate";
  return "";
 }
 /** Lower-case NFKC name without leading ▲△ marks. */
 static String normalizeName(String raw){
  String s=Normalizer.normalize(raw==null?"":raw,Normalizer.Form.NFKC).trim();
  while(!s.isEmpty()&&"▲△☗☖".indexOf(s.charAt(0))>=0)s=s.substring(1).trim();
  return s.toLowerCase(Locale.ROOT);
 }
 private static final Pattern BRACKET_TAIL=Pattern.compile("\\s*[(\\[【〔<][^()\\[\\]【】〔〕<>]*[)\\]】〕>]\\s*$");
 private static final Pattern RANK_TAIL=Pattern.compile("\\s+(\\S*(段|級|位|名人|竜王|王座|棋王|王将|棋聖|叡王|女流\\S*)|r?\\d{2,5}(\\.\\d+)?|lv\\.?\\s*\\d+|rating\\S*)$",Pattern.CASE_INSENSITIVE);
 /** Account part of a player field: "alice 三段", "alice(1500)", "▲alice【R1800】" → "alice". */
 static String baseName(String raw){
  String s=normalizeName(raw),previous;
  do{previous=s;s=BRACKET_TAIL.matcher(s).replaceFirst("");s=RANK_TAIL.matcher(s).replaceFirst("").trim();}while(!s.equals(previous)&&!s.isEmpty());
  return s.isEmpty()?normalizeName(raw):s;
 }
 /** True when a player field names the given account (rank/rating decorations ignored, case-insensitive, never a substring). */
 static boolean sameAccount(String player,String account){
  String a=baseName(account);if(a.isEmpty()||player==null||player.trim().isEmpty())return false;
  return normalizeName(player).equals(normalizeName(account))||baseName(player).equals(a);
 }
 /** Same rule as {@link #sameAccount(String,String)} using the game's cached forms. */
 static boolean sameAccount(Game g,int side,String accountNorm,String accountBase){
  if(accountBase.isEmpty())return false;String[] n=g.names();int i=side==BLACK?0:2;
  if(n[i].isEmpty())return false;return n[i].equals(accountNorm)||n[i+1].equals(accountBase);
 }
 private static String digest(String key){
  try{byte[] d=MessageDigest.getInstance("SHA-256").digest(key.getBytes(StandardCharsets.UTF_8));StringBuilder hex=new StringBuilder();for(int i=0;i<12;i++)hex.append(String.format(Locale.US,"%02x",d[i]));return hex.toString();}
  catch(Exception e){return Integer.toHexString(key.hashCode());}
 }
}
