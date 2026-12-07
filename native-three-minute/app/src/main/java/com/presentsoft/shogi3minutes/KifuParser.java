package com.presentsoft.shogi3minutes;

import java.io.*;
import java.nio.ByteBuffer;
import java.nio.charset.*;
import java.security.MessageDigest;
import java.text.Normalizer;
import java.util.*;
import java.util.regex.*;
import java.util.zip.*;

/**
 * Reads copied or downloaded game records (KIF, KI2, CSA) together with the metadata that the
 * shogi services write into them: players, start time, event/site, time control, handicap,
 * number of moves and the result. Pure Java so it can be tested on the JVM.
 *
 * BLACK is the player recorded as 先手 (下手 in handicap games), WHITE the one recorded as 後手 (上手).
 */
final class KifuParser {
 static final int BLACK=1,WHITE=-1;
 static final int UNKNOWN=0,BLACK_WIN=1,WHITE_WIN=2,DRAW=3,ABORTED=4;
 enum Format{KIF,KI2,CSA}

 static final class Game {
  Format format;
  String black="",white="",event="",site="",timeControl="",opening="",handicapName="平手",dateText="";
  boolean handicap;
  int firstMover=BLACK;
  long dateKey;          // yyyyMMddHHmmss, 0 when the record has no date
  int moves;             // moves actually played (terminal entries such as 投了 are not moves)
  int outcome=UNKNOWN;
  String reason="";      // 投了 / 詰み / 時間切れ / 反則 / 入玉宣言 / 千日手 / 持将棋 / 中断 / …
  String service="";     // 将棋ウォーズ, 将棋倶楽部24, 81道場, 将棋クエスト, lishogi …
  String text="";        // the record's own text, stored and re-parsed later
  String fingerprint="";
  private String[] names;   // cached normalized / base forms of both player fields
  int winnerSide(){return outcome==BLACK_WIN?BLACK:outcome==WHITE_WIN?WHITE:0;}
  /** {normalized black, base black, normalized white, base white} */
  String[] names(){if(names==null)names=new String[]{normalizeName(black),baseName(black),normalizeName(white),baseName(white)};return names;}
  String player(int side){return side==BLACK?black:white;}
  String sideName(int side){return handicap?(side==BLACK?"下手":"上手"):(side==BLACK?"先手":"後手");}
  /** Group used for the per-event table: the 棋戦 line when present, else service + time control. */
  String group(){
   if(!event.isEmpty())return event;
   String s=service.isEmpty()?"棋戦不明":service;return timeControl.isEmpty()?s:s+" "+timeControl;
  }
 }

 static final class Batch {
  final List<Game> games=new ArrayList<>();
  int rejected;          // non-empty pieces of text that held no recognizable game
 }

 private static final Pattern KIF_MOVE=Pattern.compile("^(\\d+)[\\s　]+(\\S.*)$");
 private static final Pattern KIF_TIME=Pattern.compile("[\\s　]*\\([\\s　]*\\d+:\\d+.*$");
 private static final Pattern KI2_MOVE=Pattern.compile("[▲△☗☖][\\s　]*[1-9１-９同]");
 private static final Pattern CSA_MOVE=Pattern.compile("^[+-]\\d{4}[A-Z]{2}$");
 private static final Pattern MADE=Pattern.compile("^まで[\\s　]*(\\d+)[\\s　]*手(.*)$");
 private static final Pattern MADE_SIDE=Pattern.compile("(先手|後手|下手|上手|▲|△|☗|☖)の?([^。、]*?)(勝ち|勝|負け|負)");
 private static final Pattern DATE=Pattern.compile("(\\d{4})\\s*[/\\-年.]\\s*(\\d{1,2})\\s*[/\\-月.]\\s*(\\d{1,2})(?:\\s*日)?(?:\\s*[(（][^)）]*[)）])?(?:\\s*T?\\s*(\\d{1,2}):(\\d{2})(?::(\\d{2}))?)?");
 private static final String[] TERMINALS={"投了","中断","持将棋","千日手","詰み","切れ負け","時間切れ","反則勝ち","反則負け","入玉勝ち","宣言勝ち","不戦勝","不戦敗","不詰"};
 private static final Set<String> START_KEYS=new HashSet<>(Arrays.asList("開始日時","対局日","棋戦","先手","後手","下手","上手","手合割","場所","表題","先手の持駒","後手の持駒","下手の持駒","上手の持駒"));

 // ---------------------------------------------------------------- text input

 static String decode(byte[] b){
  if(b.length>=3&&(b[0]&0xff)==0xEF&&(b[1]&0xff)==0xBB&&(b[2]&0xff)==0xBF)return new String(b,3,b.length-3,StandardCharsets.UTF_8);
  if(b.length>=2&&(b[0]&0xff)==0xFF&&(b[1]&0xff)==0xFE)return new String(b,2,b.length-2,StandardCharsets.UTF_16LE);
  if(b.length>=2&&(b[0]&0xff)==0xFE&&(b[1]&0xff)==0xFF)return new String(b,2,b.length-2,StandardCharsets.UTF_16BE);
  String text=strict(b,StandardCharsets.UTF_8);if(text!=null)return text;
  for(String name:new String[]{"windows-31j","Shift_JIS","EUC-JP"})try{if(Charset.isSupported(name)){text=strict(b,Charset.forName(name));if(text!=null)return text;}}catch(IllegalArgumentException ignored){}
  return new String(b,StandardCharsets.UTF_8);
 }
 private static String strict(byte[] b,Charset charset){
  try{return charset.newDecoder().onMalformedInput(CodingErrorAction.REPORT).onUnmappableCharacter(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(b)).toString();}
  catch(CharacterCodingException e){return null;}
 }
 static boolean isZip(byte[] b){return b.length>=4&&b[0]=='P'&&b[1]=='K'&&b[2]==3&&b[3]==4;}
 /** Texts of the record files inside a ZIP archive (.kif .kifu .ki2 .ki2u .csa .txt), bounded in size. */
 static List<String> unzip(byte[] archive)throws IOException{
  ArrayList<String> out=new ArrayList<>();long total=0;
  Charset names=Charset.isSupported("windows-31j")?Charset.forName("windows-31j"):StandardCharsets.ISO_8859_1;
  try(ZipInputStream zip=new ZipInputStream(new ByteArrayInputStream(archive),names)){
   ZipEntry entry;byte[] buffer=new byte[8192];
   while((entry=zip.getNextEntry())!=null){
    String name=entry.getName().toLowerCase(Locale.ROOT);
    if(entry.isDirectory()||!name.matches(".*\\.(kif|kifu|ki2|ki2u|csa|txt)$"))continue;
    ByteArrayOutputStream bytes=new ByteArrayOutputStream();int n;
    while((n=zip.read(buffer))>0){bytes.write(buffer,0,n);total+=n;if(bytes.size()>4_000_000||total>60_000_000)throw new IOException("ZIP内の棋譜が大きすぎます");}
    out.add(decode(bytes.toByteArray()));
   }
  }
  return out;
 }

 // ---------------------------------------------------------------- splitting

 static Batch parseAll(String text){
  Batch batch=new Batch();
  for(String chunk:split(text)){
   Game g=parse(chunk);
   if(g!=null)batch.games.add(g);else if(!chunk.trim().isEmpty())batch.rejected++;
  }
  return batch;
 }

 /** Splits a paste that may hold several games: a new game starts when header lines follow moves. */
 static List<String> split(String text){
  if(text==null)return Collections.emptyList();
  if(!text.isEmpty()&&text.charAt(0)=='﻿')text=text.substring(1);
  String[] lines=text.replace("\r\n","\n").replace('\r','\n').split("\n",-1);
  ArrayList<String> chunks=new ArrayList<>();StringBuilder current=new StringBuilder();boolean body=false,variation=false;int lastNumber=0;
  for(String raw:lines){
   String line=trim(raw);
   if(line.equals("/")){add(chunks,current);current.setLength(0);body=false;variation=false;lastNumber=0;continue;}
   Matcher move=KIF_MOVE.matcher(line);int number=move.matches()&&kifMoveToken(line)!=null?Integer.parseInt(move.group(1)):0;
   boolean restart=number==1&&lastNumber>=1&&!variation;
   if(body&&(startsGame(line)||restart)){add(chunks,current);current.setLength(0);body=false;variation=false;lastNumber=0;}
   current.append(raw).append('\n');
   if(line.startsWith("変化"))variation=true;
   if(number>0)lastNumber=number;
   if(isBody(line))body=true;
  }
  add(chunks,current);return chunks;
 }
 private static void add(List<String> chunks,StringBuilder b){if(b.toString().trim().length()>0)chunks.add(b.toString());}
 private static boolean startsGame(String line){
  if(line.startsWith("#KIF")||line.startsWith("# ----")||line.matches("^V\\d.*")||line.startsWith("N+")||line.startsWith("N-")||line.startsWith("$START_TIME")||line.startsWith("$EVENT")||line.equals("PI")||line.startsWith("PI")&&line.matches("PI(\\d\\d[A-Z]{2})*"))return true;
  String key=headerKey(line);return key!=null&&START_KEYS.contains(key);
 }
 private static boolean isBody(String line){
  if(line.isEmpty()||line.startsWith("*")||line.startsWith("'"))return false;
  if(line.startsWith("まで"))return true;
  if(KIF_MOVE.matcher(line).matches()&&kifMoveToken(line)!=null)return true;
  if((line.startsWith("▲")||line.startsWith("△")||line.startsWith("☗")||line.startsWith("☖"))&&KI2_MOVE.matcher(line).find())return true;
  for(String s:line.split(",")){s=s.trim();if(CSA_MOVE.matcher(s).matches()||s.startsWith("%"))return true;}
  return false;
 }

 // ---------------------------------------------------------------- one game

 static Game parse(String chunk){
  if(chunk==null)return null;
  Format format=detect(chunk);
  Game g=format==Format.CSA?parseCsa(chunk):parseKif(chunk,format);
  if(g==null)return null;
  if(g.moves==0&&(g.black.isEmpty()||g.white.isEmpty()))return null;
  g.format=format;g.text=chunk.trim()+"\n";g.service=service(g,chunk);
  return g;
 }
 private static Format detect(String chunk){
  int kif=0,ki2=0,csa=0;
  for(String raw:chunk.split("\n")){
   String line=trim(raw);if(line.isEmpty()||line.startsWith("*"))continue;
   if(line.startsWith("N+")||line.startsWith("N-")||line.matches("^V\\d.*")||line.startsWith("$"))csa++;
   for(String s:line.split(","))if(CSA_MOVE.matcher(s.trim()).matches()||s.trim().startsWith("%"))csa++;
   if(KIF_MOVE.matcher(line).matches()&&kifMoveToken(line)!=null)kif++;
   if((line.startsWith("▲")||line.startsWith("△")||line.startsWith("☗")||line.startsWith("☖"))&&KI2_MOVE.matcher(line).find())ki2++;
  }
  if(csa>kif&&csa>ki2)return Format.CSA;
  return ki2>kif?Format.KI2:Format.KIF;
 }

 private static Game parseKif(String chunk,Format format){
  Game g=new Game();ArrayList<String> tokens=new ArrayList<>();
  boolean variation=false,explicitTurn=false;int first=-1,last=0,terminalNumber=0,madeMoves=-1,ki2First=0;String terminal=null,madeRest=null,endDate=null;
  for(String raw:chunk.split("\n")){
   String line=trim(raw);
   if(line.isEmpty()||line.startsWith("*")||line.startsWith("&")||line.startsWith("#"))continue;
   if(line.startsWith("変化"))variation=true;
   if(variation)continue;
   Matcher made=MADE.matcher(line);
   if(made.matches()){madeMoves=Integer.parseInt(made.group(1));madeRest=made.group(2);continue;}
   if(format==Format.KIF){
    Matcher m=KIF_MOVE.matcher(line);String token=m.matches()?kifMoveToken(line):null;
    if(token!=null){
     int n=Integer.parseInt(m.group(1));if(first<0)first=n;
     String end=terminal(token);
     if(end!=null){if(terminal==null){terminal=end;terminalNumber=n;}}
     else if(terminal==null){last=n;tokens.add(token);}
     continue;
    }
   }else if(line.startsWith("▲")||line.startsWith("△")||line.startsWith("☗")||line.startsWith("☖")){
    Matcher m=KI2_MOVE.matcher(line);boolean any=false;
    while(m.find()){any=true;char mark=m.group().charAt(0);if(ki2First==0)ki2First=mark=='▲'||mark=='☗'?BLACK:WHITE;}
    if(any){for(String t:line.split("(?=[▲△☗☖])")){t=t.replaceAll("[\\s　]+","");if(!t.isEmpty())tokens.add(t);}continue;}
   }
   if(line.equals("後手番")||line.equals("上手番")){g.firstMover=WHITE;explicitTurn=true;continue;}
   if(line.equals("先手番")||line.equals("下手番")){g.firstMover=BLACK;explicitTurn=true;continue;}
   String key=headerKey(line);if(key==null)continue;
   String value=trim(line.substring(key.length()+1));
   switch(key){
    case "先手":case "下手":if(g.black.isEmpty())g.black=value;break;
    case "後手":case "上手":if(g.white.isEmpty())g.white=value;break;
    case "開始日時":case "対局日":if(g.dateKey==0)date(g,value);break;
    case "終了日時":if(endDate==null)endDate=value;break;
    case "棋戦":if(g.event.isEmpty())g.event=value;break;
    case "場所":if(g.site.isEmpty())g.site=value;break;
    case "持ち時間":if(g.timeControl.isEmpty())g.timeControl=value;break;
    case "戦型":if(g.opening.isEmpty())g.opening=value;break;
    case "手合割":if(!value.isEmpty()){g.handicapName=value;g.handicap=!value.startsWith("平手")&&!value.equals("その他");}break;
    case "手番":if(value.startsWith("後手")||value.startsWith("上手")){g.firstMover=WHITE;explicitTurn=true;}else if(value.startsWith("先手")||value.startsWith("下手")){g.firstMover=BLACK;explicitTurn=true;}break;
    default:break;
   }
  }
  if(format==Format.KI2){
   g.moves=tokens.size();if(ki2First!=0)g.firstMover=ki2First;else if(g.handicap&&!explicitTurn)g.firstMover=WHITE;
   first=1;last=g.moves;
  }else{
   if(g.handicap&&!explicitTurn)g.firstMover=WHITE;
   g.moves=last>0?last:Math.max(0,madeMoves);
  }
  if(first<0)first=1;
  final int firstNumber=first,mover=g.firstMover;
  java.util.function.IntUnaryOperator side=n->((n-firstNumber)%2==0)?mover:-mover;
  // Result written as a terminal entry (投了 etc.)
  int terminalOutcome=UNKNOWN;String terminalReason=null;
  if(terminal!=null){
   int s=side.applyAsInt(terminalNumber);
   switch(terminal){
    case "投了":terminalOutcome=loss(s);terminalReason="投了";break;
    case "詰み":terminalOutcome=loss(s);terminalReason="詰み";break;
    case "切れ負け":case "時間切れ":terminalOutcome=loss(s);terminalReason="時間切れ";break;
    case "反則負け":terminalOutcome=loss(s);terminalReason="反則";break;
    case "反則勝ち":terminalOutcome=win(s);terminalReason="反則";break;
    case "入玉勝ち":case "宣言勝ち":terminalOutcome=win(s);terminalReason="入玉宣言";break;
    case "不戦勝":terminalOutcome=win(s);terminalReason="不戦";break;
    case "不戦敗":terminalOutcome=loss(s);terminalReason="不戦";break;
    case "千日手":terminalOutcome=DRAW;terminalReason="千日手";break;
    case "持将棋":terminalOutcome=DRAW;terminalReason="持将棋";break;
    case "中断":terminalOutcome=ABORTED;terminalReason="中断";break;
    default:break;
   }
  }
  // Result written as a summary line (まで77手で先手の勝ち etc.)
  int madeOutcome=UNKNOWN;String madeReason=null;
  if(madeRest!=null){
   String r=madeRest;
   if(r.contains("千日手")){madeOutcome=DRAW;madeReason="千日手";}
   else if(r.contains("持将棋")){madeOutcome=DRAW;madeReason="持将棋";}
   else if(r.contains("引き分け")||r.contains("引分")){madeOutcome=DRAW;madeReason="引き分け";}
   else if(r.contains("中断")){madeOutcome=ABORTED;madeReason="中断";}
   else{
    Matcher m=MADE_SIDE.matcher(r);
    if(m.find()){
     int s=m.group(1).matches("先手|下手|▲|☗")?BLACK:WHITE;
     madeOutcome=m.group(3).startsWith("勝")?win(s):loss(s);madeReason=reasonWords(r);
    }else if(r.contains("詰")){
     int moves=madeMoves>0?madeMoves:g.moves;
     if(moves>0){madeOutcome=win(side.applyAsInt(moves));madeReason="詰み";}
    }
   }
  }
  g.outcome=madeOutcome!=UNKNOWN?madeOutcome:terminalOutcome;
  g.reason=terminalReason!=null?terminalReason:madeReason!=null?madeReason:"結果記載なし";
  if(g.dateKey==0&&endDate!=null)date(g,endDate);
  g.fingerprint=fingerprint(g,tokens);
  return g;
 }
 private static String reasonWords(String r){
  if(r.contains("時間切れ")||r.contains("切れ負け")||r.contains("切れ"))return r.contains("接続")?"切断":"時間切れ";
  if(r.contains("切断")||r.contains("接続"))return "切断";
  if(r.contains("反則"))return "反則";
  if(r.contains("入玉")||r.contains("宣言"))return "入玉宣言";
  if(r.contains("詰"))return "詰み";
  if(r.contains("不戦"))return "不戦";
  return "投了";
 }
 static String kifMoveToken(String line){
  Matcher m=KIF_MOVE.matcher(line);if(!m.matches())return null;
  String token=KIF_TIME.matcher(m.group(2)).replaceFirst("");
  token=token.replaceAll("[\\s　]+","").replaceAll("\\+$","");
  if(token.isEmpty())return null;
  char c=token.charAt(0);
  if((c>='1'&&c<='9')||(c>='１'&&c<='９')||c=='同'||terminal(token)!=null||token.startsWith("封じ手"))return token;
  return null;
 }
 private static String terminal(String token){for(String t:TERMINALS)if(token.startsWith(t))return t;return null;}

 private static Game parseCsa(String chunk){
  Game g=new Game();ArrayList<String> tokens=new ArrayList<>();
  int lastMover=0;String end=null,summary=null;boolean custom=false,removed=false,sawTurn=false;
  for(String raw:chunk.split("\n")){
   String line=trim(raw);if(line.isEmpty())continue;
   if(line.startsWith("'")){if(line.startsWith("'summary:"))summary=line.substring(9);continue;}
   for(String part:line.split(",")){
    String s=part.trim();if(s.isEmpty())continue;
    if(s.startsWith("N+")){if(g.black.isEmpty())g.black=trim(s.substring(2));}
    else if(s.startsWith("N-")){if(g.white.isEmpty())g.white=trim(s.substring(2));}
    else if(s.startsWith("$EVENT:")){if(g.event.isEmpty())g.event=trim(s.substring(7));}
    else if(s.startsWith("$SITE:")){if(g.site.isEmpty())g.site=trim(s.substring(6));}
    else if(s.startsWith("$START_TIME:")){if(g.dateKey==0)date(g,s.substring(12));}
    else if(s.startsWith("$TIME_LIMIT:")){if(g.timeControl.isEmpty())g.timeControl=trim(s.substring(12));}
    else if(s.startsWith("$OPENING:")){if(g.opening.isEmpty())g.opening=trim(s.substring(9));}
    else if(s.startsWith("PI")){if(s.length()>2)removed=true;}
    else if(s.matches("^P[1-9+-].*")){custom=true;}
    else if((s.equals("+")||s.equals("-"))&&!sawTurn){g.firstMover=s.equals("+")?BLACK:WHITE;sawTurn=true;}
    else if(CSA_MOVE.matcher(s).matches()){if(end==null){tokens.add(s);lastMover=s.charAt(0)=='+'?BLACK:WHITE;}}
    else if(s.startsWith("%")){if(end==null)end=s;}
   }
  }
  g.moves=tokens.size();
  g.handicap=removed||custom&&g.firstMover==WHITE;if(g.handicap)g.handicapName="駒落ち";
  int toMove=lastMover==0?g.firstMover:-lastMover;
  if(end!=null){
   switch(end){
    case "%TORYO":g.outcome=loss(toMove);g.reason="投了";break;
    case "%TSUMI":g.outcome=loss(toMove);g.reason="詰み";break;
    case "%TIME_UP":g.outcome=loss(toMove);g.reason="時間切れ";break;
    case "%ILLEGAL_MOVE":g.outcome=loss(toMove);g.reason="反則";break;
    case "%+ILLEGAL_ACTION":g.outcome=WHITE_WIN;g.reason="反則";break;
    case "%-ILLEGAL_ACTION":g.outcome=BLACK_WIN;g.reason="反則";break;
    case "%KACHI":g.outcome=win(toMove);g.reason="入玉宣言";break;
    case "%SENNICHITE":g.outcome=DRAW;g.reason="千日手";break;
    case "%JISHOGI":g.outcome=DRAW;g.reason="持将棋";break;
    case "%HIKIWAKE":g.outcome=DRAW;g.reason="引き分け";break;
    case "%MAX_MOVES":g.outcome=DRAW;g.reason="手数上限";break;
    case "%CHUDAN":g.outcome=ABORTED;g.reason="中断";break;
    default:g.reason="結果記載なし";break;
   }
  }
  if(g.outcome==UNKNOWN&&summary!=null){
   // Floodgate style: 'summary:toryo:alice lose:bob win
   String[] parts=summary.split(":");
   for(int i=1;i<parts.length;i++){
    String p=parts[i].trim();int space=p.lastIndexOf(' ');if(space<0)continue;
    String name=p.substring(0,space).trim(),result=p.substring(space+1).trim();
    int s=name.equals(g.black)?BLACK:name.equals(g.white)?WHITE:0;if(s==0)continue;
    if(result.equals("win"))g.outcome=win(s);else if(result.equals("lose"))g.outcome=loss(s);else if(result.equals("draw"))g.outcome=DRAW;
   }
   if(g.outcome!=UNKNOWN){String r=parts[0].toLowerCase(Locale.ROOT);g.reason=r.contains("time")?"時間切れ":r.contains("illegal")?"反則":r.contains("sennichite")?"千日手":r.contains("jishogi")||r.contains("kachi")?"入玉宣言":r.contains("tsumi")?"詰み":"投了";}
  }
  if(g.reason.isEmpty())g.reason="結果記載なし";
  g.fingerprint=fingerprint(g,tokens);
  return g;
 }

 // ---------------------------------------------------------------- helpers

 private static int win(int side){return side==BLACK?BLACK_WIN:WHITE_WIN;}
 private static int loss(int side){return side==BLACK?WHITE_WIN:BLACK_WIN;}
 static String trim(String s){
  int a=0,b=s.length();
  while(a<b&&(Character.isWhitespace(s.charAt(a))||s.charAt(a)=='　'||s.charAt(a)=='﻿'))a++;
  while(b>a&&(Character.isWhitespace(s.charAt(b-1))||s.charAt(b-1)=='　'))b--;
  return s.substring(a,b);
 }
 /** Key of a "key：value" header line, or null. Accepts full and half width colons. */
 static String headerKey(String line){
  int i=-1;for(int k=0;k<line.length()&&k<14;k++){char c=line.charAt(k);if(c=='：'||c==':'){i=k;break;}}
  if(i<=0)return null;String key=line.substring(0,i);
  for(int k=0;k<key.length();k++){char c=key.charAt(k);if(Character.isWhitespace(c)||c=='　'||c=='|'||c=='+')return null;}
  return key;
 }
 private static void date(Game g,String value){
  Matcher m=DATE.matcher(Normalizer.normalize(value,Normalizer.Form.NFKC));if(!m.find())return;
  int y=Integer.parseInt(m.group(1)),mo=Integer.parseInt(m.group(2)),d=Integer.parseInt(m.group(3));
  if(mo<1||mo>12||d<1||d>31)return;
  int h=m.group(4)==null?0:Integer.parseInt(m.group(4)),mi=m.group(5)==null?0:Integer.parseInt(m.group(5)),s=m.group(6)==null?0:Integer.parseInt(m.group(6));
  g.dateKey=((((y*100L+mo)*100+d)*100+h)*100+mi)*100+s;
  g.dateText=String.format(Locale.US,"%04d/%02d/%02d",y,mo,d)+(m.group(4)==null?"":String.format(Locale.US," %02d:%02d",h,mi));
 }
 static String service(Game g,String chunk){
  StringBuilder header=new StringBuilder();
  for(String raw:chunk.split("\n")){String line=trim(raw);if(isBody(line))break;header.append(line).append('\n');}
  String s=Normalizer.normalize(header.toString(),Normalizer.Form.NFKC).toLowerCase(Locale.ROOT);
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
  String s=trim(Normalizer.normalize(raw==null?"":raw,Normalizer.Form.NFKC));
  while(!s.isEmpty()&&"▲△☗☖".indexOf(s.charAt(0))>=0)s=trim(s.substring(1));
  return s.toLowerCase(Locale.ROOT);
 }
 private static final Pattern BRACKET_TAIL=Pattern.compile("\\s*[(\\[【〔<][^()\\[\\]【】〔〕<>]*[)\\]】〕>]\\s*$");
 private static final Pattern RANK_TAIL=Pattern.compile("\\s+(\\S*(段|級|位|名人|竜王|王座|棋王|王将|棋聖|叡王|女流\\S*)|r?\\d{2,5}(\\.\\d+)?|lv\\.?\\s*\\d+|rating\\S*)$",Pattern.CASE_INSENSITIVE);
 /** Account part of a player field: "alice 三段", "alice(1500)", "▲alice（R1800）" → "alice". */
 static String baseName(String raw){
  String s=normalizeName(raw),previous;
  do{previous=s;s=BRACKET_TAIL.matcher(s).replaceFirst("");s=RANK_TAIL.matcher(s).replaceFirst("");s=trim(s);}while(!s.equals(previous)&&!s.isEmpty());
  return s.isEmpty()?normalizeName(raw):s;
 }
 /** True when a player field names the given account (rank/rating decorations ignored, case-insensitive). */
 static boolean sameAccount(String player,String account){
  String a=baseName(account);if(a.isEmpty()||player==null||player.isEmpty())return false;
  return normalizeName(player).equals(normalizeName(account))||baseName(player).equals(a);
 }
 /** Same rule as {@link #sameAccount(String,String)} for a game's player, using the game's cached forms. */
 static boolean sameAccount(Game g,int side,String accountNorm,String accountBase){
  if(accountBase.isEmpty())return false;String[] n=g.names();int i=side==BLACK?0:2;
  if(n[i].isEmpty())return false;return n[i].equals(accountNorm)||n[i+1].equals(accountBase);
 }
 private static String fingerprint(Game g,List<String> tokens){
  StringBuilder key=new StringBuilder();
  key.append(baseName(g.black)).append('|').append(baseName(g.white)).append('|').append(g.dateKey).append('|');
  for(String t:tokens)key.append(Normalizer.normalize(t,Normalizer.Form.NFKC)).append(',');
  key.append('|').append(g.outcome);
  try{
   byte[] d=MessageDigest.getInstance("SHA-256").digest(key.toString().getBytes(StandardCharsets.UTF_8));
   StringBuilder hex=new StringBuilder();for(int i=0;i<12;i++)hex.append(String.format(Locale.US,"%02x",d[i]));return hex.toString();
  }catch(Exception e){return Integer.toHexString(key.toString().hashCode());}
 }
}
