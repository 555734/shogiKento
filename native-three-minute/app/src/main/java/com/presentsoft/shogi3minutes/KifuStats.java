package com.presentsoft.shogi3minutes;

import java.text.Normalizer;import java.util.*;import java.util.regex.*;

/**
 * Personal results from the copied records in the archive ("過去の棋譜"). A game counts as the user's
 * when exactly one of its player fields names one of the user's account names. Win rate =
 * wins / (wins + losses); draws, aborted games and records without a result are counted separately and
 * never as wins or losses. Matches played in this app (source "match") are not copied records and are
 * not analysed. iOS has the same rules in KifuAnalysis.swift.
 */
final class KifuStats {
 static final int WIN=1,LOSS=-1,DRAW=0,OTHER=2;
 static final int ROLLING=20;
 static final String[] BUCKETS={"〜40","41-60","61-80","81-100","101-120","121-140","141-160","161〜"};
 /** The same move ranges in words, for the takeaway sentences. */
 static final String[] BUCKET_WORDS={"40手以下","41〜60手","61〜80手","81〜100手","101〜120手","121〜140手","141〜160手","161手以上"};
 /** Results strip length, the "recent" window of the takeaways, and the months shown. */
 static final int RECENT=20,LAST=10,MONTHS=12;
 static final String[] TIME_BANDS={"朝","昼","夜","深夜"},TIME_HOURS={"5〜11時","11〜17時","17〜23時","23〜5時"};
 static final String[] WEEKDAYS={"月","火","水","木","金","土","日"};
 static final int STRONGER=0,EQUAL=1,WEAKER=2;
 static final String[] STRENGTH={"格上","同格","格下"};
 /** A rating difference below this many points counts as 同格. */
 static final int RATING_EQUAL=100;
 static int bucket(int moves){if(moves<=40)return 0;if(moves>160)return 7;return (moves-41)/20+1;}

 /** One copied record of the archive with its metadata. */
 static final class Entry {
  final String id;final KifuParser.Game game;final long saved;
  /** 戦型 judged from the moves, or null (not from the standard start, or fewer than KifuOpening.MIN_PLIES moves). */
  final KifuOpening opening;
  Entry(String id,KifuParser.Game game,long saved,KifuOpening opening){this.id=id;this.game=game;this.saved=saved;this.opening=opening;}
  /** Played date when the record has one, else the time it was saved; both as yyyyMMddHHmmss. */
  long sortKey(){if(game.dateKey!=0)return game.dateKey;Calendar c=Calendar.getInstance();c.setTimeInMillis(saved);return ((((c.get(Calendar.YEAR)*100L+c.get(Calendar.MONTH)+1)*100+c.get(Calendar.DAY_OF_MONTH))*100+c.get(Calendar.HOUR_OF_DAY))*100+c.get(Calendar.MINUTE))*100+c.get(Calendar.SECOND);}
 }

 /**
  * The archive record as an analysis entry, or null when it is not a copied record with its text
  * (in-app matches, and records migrated from before v1.11.0 that kept no text).
  */
 static Entry entry(SavedRecord r){
  if(!"import".equals(r.source)||r.originalText==null||r.originalText.trim().isEmpty())return null;
  KifuParser.Game g=KifuParser.parse(r.originalText);if(g==null)return null;
  // The importer replays every move: a record that ends in mate or repetition without a written
  // result still has one (KifRecord stores ShogiGame's result).
  if(g.outcome==KifuParser.UNKNOWN&&g.moves==r.lastPly()&&g.moves>0){
   if("詰み".equals(r.result)){g.outcome=KifuParser.win(g.moves%2==1?KifuParser.BLACK:KifuParser.WHITE);g.reason="詰み";}
   else if(r.result.startsWith("千日手")){g.outcome=KifuParser.DRAW;g.reason="千日手";}
  }
  return new Entry(r.id,g,r.created,KifuOpening.of(r.positions));
 }
 /** Copied records of the archive, plus how many records were skipped (no text). */
 static List<Entry> entries(List<SavedRecord> records,int[] withoutText){
  ArrayList<Entry> out=new ArrayList<>();int skipped=0;
  for(SavedRecord r:records){if(!"import".equals(r.source))continue;Entry e=entry(r);if(e==null)skipped++;else out.add(e);}
  if(withoutText!=null&&withoutText.length>0)withoutText[0]=skipped;
  return out;
 }

 static final class Tally {
  int wins,losses,draws,other;
  int decided(){return wins+losses;}
  int games(){return wins+losses+draws+other;}
  /** Win rate in [0,1], or NaN when there are no decided games. */
  double rate(){return decided()==0?Double.NaN:wins/(double)decided();}
  void add(int result){if(result==WIN)wins++;else if(result==LOSS)losses++;else if(result==DRAW)draws++;else other++;}
 }

 /** One of the user's games, seen from the user's side. */
 static final class Mine {
  final Entry entry;final KifuParser.Game game;final int side,result;
  Mine(Entry entry,int side){
   this.entry=entry;game=entry.game;this.side=side;int w=game.winnerSide();
   result=game.outcome==KifuParser.DRAW?DRAW:w==0?OTHER:w==side?WIN:LOSS;
  }
 }

 static final class MoveSummary {
  int count,min,max;double average,median;
  static MoveSummary of(List<Integer> moves){
   MoveSummary s=new MoveSummary();s.count=moves.size();if(s.count==0)return s;
   ArrayList<Integer> sorted=new ArrayList<>(moves);Collections.sort(sorted);
   long sum=0;for(int m:sorted)sum+=m;s.average=sum/(double)s.count;s.min=sorted.get(0);s.max=sorted.get(s.count-1);
   s.median=s.count%2==1?sorted.get(s.count/2):(sorted.get(s.count/2-1)+sorted.get(s.count/2))/2.0;return s;
  }
 }

 final List<String> accounts;
 final String filter;
 /** Copied records analysed (after removing duplicates), duplicates removed, and the reasons others were left out. */
 int records,duplicates,unmatched,bothMatched,filteredOut;
 final List<Mine> mine=new ArrayList<>();          // newest first
 final List<Entry> listed=new ArrayList<>();       // every record that passes the filter, newest first
 final Tally all=new Tally(),sente=new Tally(),gote=new Tally();
 final int[] winBuckets=new int[BUCKETS.length],lossBuckets=new int[BUCKETS.length];
 MoveSummary winMoves=new MoveSummary(),lossMoves=new MoveSummary();
 final LinkedHashMap<String,Integer> winReasons=new LinkedHashMap<>(),lossReasons=new LinkedHashMap<>();
 final LinkedHashMap<String,Tally> groups=new LinkedHashMap<>();
 /** Chronological decided games: rolling win rate over the last ROLLING games and the cumulative rate. */
 double[] rolling=new double[0],cumulative=new double[0];
 String firstDate="",lastDate="";
 /** Same games: running wins minus losses (勝ち越し・貯金). */
 int[] balance=new int[0];
 /** The user's last RECENT games, oldest first (every result). */
 final List<Mine> recent=new ArrayList<>();
 /** Signed current streak (+wins, -losses; a draw ends it, games without a result are skipped) and the longest ones. */
 int streak,longestWins,longestLosses;
 /** The last LAST decided games. */
 final Tally last=new Tally();
 /** Played month (yyyy/MM, oldest first, at most MONTHS) and the games without a played date. */
 final LinkedHashMap<String,Tally> months=new LinkedHashMap<>();int undated;
 /** By time of day (records with a time) and weekday (records with a date, Monday first). */
 final Tally[] timeBands={new Tally(),new Tally(),new Tally(),new Tally()},weekdays=new Tally[7];int untimed;
 /** Against stronger / equal / weaker opponents, when both player fields carry comparable ranks or ratings. */
 final Tally[] strength={new Tally(),new Tally(),new Tally()};int compared;
 /** By the opening (戦型) written in the record. */
 final LinkedHashMap<String,Tally> openings=new LinkedHashMap<>();
 /** By the 戦型 judged from the moves (KifuOpening): the user's games judged and not judged. */
 int styled,unstyled;
 /** Formation from the user's side (FORMS), the user's and the opponent's strategy (KifuOpening.STYLES), 相居飛車 kinds. */
 final Tally[] forms=tallies(4),myStyles=tallies(5),opponentStyles=tallies(5),kinds=tallies(5);
 static final int AI_IBISHA=0,TAIKO_IBISHA=1,TAIKO_FURIBISHA=2,AI_FURIBISHA=3;
 static final String[] FORMS={"相居飛車","対抗形・自分が居飛車","対抗形・自分が振り飛車","相振り飛車"};
 static Tally[] tallies(int n){Tally[] t=new Tally[n];for(int i=0;i<n;i++)t[i]=new Tally();return t;}
 /** Formation of a judged game from the user's side. */
 static int form(KifuOpening o,int side){int me=o.style(side),them=o.style(-side);return me==KifuOpening.IBISHA?(them==KifuOpening.IBISHA?AI_IBISHA:TAIKO_IBISHA):(them==KifuOpening.IBISHA?TAIKO_FURIBISHA:AI_FURIBISHA);}

 private KifuStats(List<String> accounts,String filter){this.accounts=accounts;this.filter=filter==null?"":filter;for(int i=0;i<7;i++)weekdays[i]=new Tally();}

 /** Which side of the game is the user: BLACK, WHITE, 0 for none, 2 when both fields match. */
 static int side(KifuParser.Game g,List<String> accounts){
  boolean b=false,w=false;
  for(String a:accounts){String norm=KifuParser.normalizeName(a),base=KifuParser.baseName(a);if(KifuParser.sameAccount(g,KifuParser.BLACK,norm,base))b=true;if(KifuParser.sameAccount(g,KifuParser.WHITE,norm,base))w=true;}
  return b&&w?2:b?KifuParser.BLACK:w?KifuParser.WHITE:0;
 }
 static String siteOf(KifuParser.Game g){return g.service.isEmpty()?"サイト不明":g.service;}
 /**
  * Whether a record passes the filter: site:, event:, or a judged 戦型 of the user's games — style: (the
  * user's strategy), versus: (the opponent's), form: (FORMS) or kind: (相居飛車 kind). side is the user's.
  */
 static boolean accepts(Entry e,int side,String filter){
  if(filter==null||filter.isEmpty())return true;KifuParser.Game g=e.game;
  if(filter.startsWith("site:"))return siteOf(g).equals(filter.substring(5));
  if(filter.startsWith("event:"))return g.group().equals(filter.substring(6));
  String value=filter.substring(filter.indexOf(':')+1);KifuOpening o=e.opening;
  if(o==null||side!=KifuParser.BLACK&&side!=KifuParser.WHITE)return false;
  if(filter.startsWith("style:"))return KifuOpening.STYLES[o.style(side)].equals(value);
  if(filter.startsWith("versus:"))return KifuOpening.STYLES[o.style(-side)].equals(value);
  if(filter.startsWith("form:"))return FORMS[form(o,side)].equals(value);
  if(filter.startsWith("kind:"))return o.kind>=0&&KifuOpening.KINDS[o.kind].equals(value);
  return true;
 }
 static String filterLabel(String filter){
  if(filter==null||filter.isEmpty())return "すべての棋譜";String value=filter.substring(filter.indexOf(':')+1);
  if(filter.startsWith("style:"))return "自分が"+value;
  if(filter.startsWith("versus:"))return "相手が"+value;
  return value;
 }

 /** Newest first (played date, else saved time), then by id for a stable order. */
 static List<Entry> newestFirst(List<Entry> entries){
  ArrayList<Entry> list=new ArrayList<>(entries);
  list.sort((a,b)->{int c=Long.compare(b.sortKey(),a.sortKey());return c!=0?c:a.id.compareTo(b.id);});
  return list;
 }
 /** One entry per game: the same game copied twice (other comments or spacing) is counted once. */
 static List<Entry> unique(List<Entry> entries,int[] removed){
  LinkedHashMap<String,Entry> seen=new LinkedHashMap<>();int n=0;
  for(Entry e:newestFirst(entries)){if(seen.containsKey(e.game.fingerprint))n++;else seen.put(e.game.fingerprint,e);}
  if(removed!=null&&removed.length>0)removed[0]=n;
  return new ArrayList<>(seen.values());
 }

 static KifuStats compute(List<Entry> entries,List<String> accounts,String filter){
  KifuStats s=new KifuStats(accounts,filter);int[] removed=new int[1];List<Entry> games=unique(entries,removed);
  s.duplicates=removed[0];s.records=games.size();
  ArrayList<Integer> wins=new ArrayList<>(),losses=new ArrayList<>();
  HashMap<String,Integer> winReasons=new HashMap<>(),lossReasons=new HashMap<>();HashMap<String,Tally> groups=new HashMap<>();
  for(Entry e:games){
   KifuParser.Game g=e.game;int side=side(g,accounts);
   if(!accepts(e,side,s.filter)){s.filteredOut++;continue;}
   s.listed.add(e);
   if(side==0){s.unmatched++;continue;}
   if(side==2){s.bothMatched++;continue;}
   Mine m=new Mine(e,side);s.mine.add(m);s.all.add(m.result);
   (side==KifuParser.BLACK?s.sente:s.gote).add(m.result);
   groups.computeIfAbsent(g.group(),k->new Tally()).add(m.result);
   if(m.result==WIN){wins.add(g.moves);s.winBuckets[bucket(g.moves)]++;winReasons.merge(g.reason,1,Integer::sum);}
   if(m.result==LOSS){losses.add(g.moves);s.lossBuckets[bucket(g.moves)]++;lossReasons.merge(g.reason,1,Integer::sum);}
  }
  s.winMoves=MoveSummary.of(wins);s.lossMoves=MoveSummary.of(losses);
  sortCounts(winReasons,s.winReasons);sortCounts(lossReasons,s.lossReasons);
  ArrayList<Map.Entry<String,Tally>> g=new ArrayList<>(groups.entrySet());
  g.sort((a,b)->{int c=Integer.compare(b.getValue().games(),a.getValue().games());return c!=0?c:a.getKey().compareTo(b.getKey());});
  for(Map.Entry<String,Tally> e:g)s.groups.put(e.getKey(),e.getValue());
  ArrayList<Mine> chronological=new ArrayList<>();
  for(int i=s.mine.size()-1;i>=0;i--)if(s.mine.get(i).result==WIN||s.mine.get(i).result==LOSS)chronological.add(s.mine.get(i));
  int n=chronological.size();s.rolling=new double[n];s.cumulative=new double[n];int total=0;
  for(int i=0;i<n;i++){
   if(chronological.get(i).result==WIN)total++;s.cumulative[i]=total/(double)(i+1);
   int from=Math.max(0,i-ROLLING+1),w=0;for(int k=from;k<=i;k++)if(chronological.get(k).result==WIN)w++;
   s.rolling[i]=w/(double)(i-from+1);
  }
  if(n>0){s.firstDate=chronological.get(0).game.dateText;s.lastDate=chronological.get(n-1).game.dateText;}
  s.balance=new int[n];int running=0;for(int i=0;i<n;i++){running+=chronological.get(i).result==WIN?1:-1;s.balance[i]=running;}
  for(int i=Math.max(0,n-LAST);i<n;i++)s.last.add(chronological.get(i).result);
  ArrayList<Mine> oldest=new ArrayList<>(s.mine);Collections.reverse(oldest);
  s.recent.addAll(oldest.subList(Math.max(0,oldest.size()-RECENT),oldest.size()));
  int run=0;for(Mine m:oldest){
   if(m.result==WIN)run=run>0?run+1:1;else if(m.result==LOSS)run=run<0?run-1:-1;else if(m.result==DRAW)run=0;else continue;
   s.longestWins=Math.max(s.longestWins,run);s.longestLosses=Math.max(s.longestLosses,-run);
  }
  s.streak=run;
  TreeMap<String,Tally> byMonth=new TreeMap<>();HashMap<String,Tally> byOpening=new HashMap<>();
  for(Mine m:oldest){
   KifuParser.Game game=m.game;
   if(game.dateKey==0)s.undated++;
   else{
    long d=game.dateKey;int year=(int)(d/10000000000L),month=(int)(d/100000000L%100),day=(int)(d/1000000L%100),hour=(int)(d/10000L%100);
    byMonth.computeIfAbsent(String.format(Locale.US,"%04d/%02d",year,month),k->new Tally()).add(m.result);
    s.weekdays[weekday(year,month,day)].add(m.result);
    if(hasTime(game))s.timeBands[timeBand(hour)].add(m.result);else s.untimed++;
   }
   if(game.dateKey==0)s.untimed++;
   int k=compare(strength(game.player(m.side)),strength(game.player(-m.side)));if(k>=0){s.strength[k].add(m.result);s.compared++;}
   if(!game.opening.isEmpty())byOpening.computeIfAbsent(game.opening,x->new Tally()).add(m.result);
   KifuOpening o=m.entry.opening;
   if(o==null)s.unstyled++;
   else{
    s.styled++;s.forms[form(o,m.side)].add(m.result);s.myStyles[o.style(m.side)].add(m.result);s.opponentStyles[o.style(-m.side)].add(m.result);
    if(o.kind>=0)s.kinds[o.kind].add(m.result);
   }
  }
  ArrayList<String> keys=new ArrayList<>(byMonth.keySet());for(String key:keys.subList(Math.max(0,keys.size()-MONTHS),keys.size()))s.months.put(key,byMonth.get(key));
  ArrayList<Map.Entry<String,Tally>> o=new ArrayList<>(byOpening.entrySet());
  o.sort((a,b)->{int c=Integer.compare(b.getValue().games(),a.getValue().games());return c!=0?c:a.getKey().compareTo(b.getKey());});
  for(Map.Entry<String,Tally> e:o)s.openings.put(e.getKey(),e.getValue());
  return s;
 }
 /** Monday 0 … Sunday 6 (Sakamoto's method on the proleptic Gregorian calendar). */
 static int weekday(int y,int m,int d){int[] t={0,3,2,5,0,3,5,1,4,6,2,4};if(m<3)y--;int sunday=((y+y/4-y/100+y/400+t[m-1]+d)%7+7)%7;return (sunday+6)%7;}
 /** 朝 5–10時台, 昼 11–16時台, 夜 17–22時台, 深夜 23–4時台. */
 static int timeBand(int hour){return hour>=5&&hour<11?0:hour>=11&&hour<17?1:hour>=17&&hour<23?2:3;}
 static boolean hasTime(KifuParser.Game g){return g.dateText.length()>10;}
 private static final Pattern RATING=Pattern.compile("(?:[(\\[【]\\s*r?\\s*([0-9]{3,4})(?:\\.[0-9]+)?\\s*[)\\]】]|\\s+r?([0-9]{3,4})(?:\\.[0-9]+)?)$",Pattern.CASE_INSENSITIVE);
 private static final Pattern RANK=Pattern.compile("\\s+(初|[一二三四五六七八九十]{1,3}|[0-9]{1,2})(段|級)$");
 /** {1, rating} or {2, rank} from a player field's decoration (n段 → n, n級 → 1-n), or null. */
 static int[] strength(String raw){
  String s=Normalizer.normalize(raw==null?"":raw,Normalizer.Form.NFKC).trim();
  Matcher m=RATING.matcher(s);if(m.find())return new int[]{1,Integer.parseInt(m.group(1)!=null?m.group(1):m.group(2))};
  m=RANK.matcher(s);if(!m.find())return null;int n=number(m.group(1));if(n<=0)return null;
  return new int[]{2,m.group(2).equals("段")?n:1-n};
 }
 private static int number(String s){
  if(s.equals("初"))return 1;if(s.charAt(0)>='0'&&s.charAt(0)<='9')return Integer.parseInt(s);
  String digits="一二三四五六七八九";int ten=s.indexOf('十');
  if(ten<0)return s.length()==1?digits.indexOf(s.charAt(0))+1:-1;
  int high=ten==0?1:digits.indexOf(s.charAt(0))+1,low=ten==s.length()-1?0:digits.indexOf(s.charAt(ten+1))+1;
  return high*10+low;
 }
 /** STRONGER / EQUAL / WEAKER for the opponent, or -1 when the two decorations cannot be compared. */
 static int compare(int[] me,int[] opponent){
  if(me==null||opponent==null||me[0]!=opponent[0])return -1;int d=opponent[1]-me[1];
  if(me[0]==1)return d>=RATING_EQUAL?STRONGER:d<=-RATING_EQUAL?WEAKER:EQUAL;
  return d>0?STRONGER:d<0?WEAKER:EQUAL;
 }

 /** Plain-language takeaways, each only when there are enough games to say it. iOS writes the same sentences. */
 List<String> insights(){
  ArrayList<String> out=new ArrayList<>();
  if(all.decided()>=LAST){
   double d=points(last.rate()-all.rate());String head="直近"+LAST+"局は"+last.wins+"勝"+last.losses+"敗（"+percent(last.rate())+"）で、通算の勝率（"+percent(all.rate())+"）";
   out.add(Math.abs(d)<5?head+"とほぼ同じです。":head+"より"+one(Math.abs(d))+"ポイント"+(d>0?"高い":"低い")+"です。");
  }
  if(all.decided()>=5){
   String longest="最長連勝"+longestWins+"・最長連敗"+longestLosses;
   out.add(streak>=2?"いま"+streak+"連勝中です（"+longest+"）。":streak<=-2?"いま"+(-streak)+"連敗中です（"+longest+"）。":"最長連勝は"+longestWins+"、最長連敗は"+longestLosses+"です。");
  }
  if(sente.decided()>=3&&gote.decided()>=3){
   double d=points(sente.rate()-gote.rate());String ps=percent(sente.rate()),pg=percent(gote.rate());
   out.add(Math.abs(d)<5?"先手（"+ps+"）と後手（"+pg+"）の勝率はほぼ同じです。":d>0?"先手の勝率（"+ps+"）が後手（"+pg+"）より"+one(d)+"ポイント高いです。":"後手の勝率（"+pg+"）が先手（"+ps+"）より"+one(-d)+"ポイント高いです。");
  }
  if(all.losses>=3){
   int most=0;for(int i=1;i<lossBuckets.length;i++)if(lossBuckets[i]>lossBuckets[most])most=i;
   out.add("負けた将棋は"+BUCKET_WORDS[most]+"が最も多く、"+lossBuckets[most]+"局です。");
   ArrayList<Map.Entry<String,Integer>> r=new ArrayList<>(lossReasons.entrySet());StringBuilder b=new StringBuilder("負け方は");
   for(int i=0;i<Math.min(2,r.size());i++){if(i>0)b.append("、");b.append(r.get(i).getKey()).append("が").append(r.get(i).getValue()).append("局（").append(share(r.get(i).getValue(),all.losses)).append("%）");}
   out.add(b.append("です。").toString());
  }
  if(compared>=3){
   StringBuilder b=new StringBuilder("相手の段級・レートとの比較では");
   for(int k=0;k<3;k++){if(strength[k].games()==0)continue;b.append("、").append(STRENGTH[k]).append("に").append(strength[k].wins).append("勝").append(strength[k].losses).append("敗");}
   out.add(b.append("です。").toString());
  }
  int best=-1,bands=0;for(int k=0;k<4;k++){if(timeBands[k].decided()<3)continue;bands++;if(best<0||timeBands[k].rate()>timeBands[best].rate())best=k;}
  if(bands>=2)out.add("勝率が最も高い時間帯は"+TIME_BANDS[best]+"（"+TIME_HOURS[best]+"）の"+percent(timeBands[best].rate())+"です。");
  if(styled>0){
   int top=0;for(int k=1;k<myStyles.length;k++)if(myStyles[k].games()>myStyles[top].games())top=k;
   if(myStyles[top].games()>=3&&myStyles[top].decided()>0)out.add("指し手から判定した自分の戦法は"+KifuOpening.STYLES[top]+"が最も多く"+myStyles[top].games()+"局、勝率"+percent(myStyles[top].rate())+"です。");
   int worst=-1,styles=0;for(int k=0;k<opponentStyles.length;k++){if(opponentStyles[k].decided()<3)continue;styles++;if(worst<0||opponentStyles[k].rate()<opponentStyles[worst].rate())worst=k;}
   if(styles>=2)out.add("相手の戦法では、"+KifuOpening.STYLES[worst]+"を相手にした勝率が最も低く"+percent(opponentStyles[worst].rate())+"（"+opponentStyles[worst].wins+"勝"+opponentStyles[worst].losses+"敗）です。");
  }
  if(!openings.isEmpty()){Map.Entry<String,Tally> top=openings.entrySet().iterator().next();if(top.getValue().games()>=2&&top.getValue().decided()>0)out.add("棋譜に記載の戦型では"+top.getKey()+"が最も多く"+top.getValue().games()+"局、勝率"+percent(top.getValue().rate())+"です。");}
  return out;
 }
 /** Percentage points rounded half up to one decimal (the same arithmetic on iOS). */
 static double points(double rateDifference){return Math.floor(rateDifference*1000+0.5)/10;}
 static int share(int n,int total){return (int)Math.floor(100.0*n/total+0.5);}
 static String one(double x){return String.format(Locale.US,"%.1f",x);}
 private static void sortCounts(Map<String,Integer> in,LinkedHashMap<String,Integer> out){
  ArrayList<Map.Entry<String,Integer>> list=new ArrayList<>(in.entrySet());
  list.sort((a,b)->{int c=Integer.compare(b.getValue(),a.getValue());return c!=0?c:a.getKey().compareTo(b.getKey());});
  for(Map.Entry<String,Integer> e:list)out.put(e.getKey(),e.getValue());
 }

 /** Player names in the records by frequency (rank and rating decorations removed), to suggest the user's accounts. */
 static List<Map.Entry<String,Integer>> candidateNames(List<Entry> entries){
  HashMap<String,Integer> counts=new HashMap<>();HashMap<String,String> display=new HashMap<>();
  for(Entry e:unique(entries,null))for(String raw:new String[]{e.game.black,e.game.white}){
   if(raw==null||raw.trim().isEmpty())continue;String key=KifuParser.baseName(raw);if(key.isEmpty())continue;
   counts.merge(key,1,Integer::sum);display.putIfAbsent(key,displayBase(raw));
  }
  ArrayList<Map.Entry<String,Integer>> list=new ArrayList<>();
  for(Map.Entry<String,Integer> c:counts.entrySet())list.add(new AbstractMap.SimpleEntry<>(display.get(c.getKey()),c.getValue()));
  list.sort((a,b)->{int c=Integer.compare(b.getValue(),a.getValue());return c!=0?c:a.getKey().compareToIgnoreCase(b.getKey());});
  return list;
 }
 /** Base name in its original letter case. */
 static String displayBase(String raw){
  String base=KifuParser.baseName(raw),norm=java.text.Normalizer.normalize(raw.trim(),java.text.Normalizer.Form.NFKC);
  while(!norm.isEmpty()&&"▲△☗☖".indexOf(norm.charAt(0))>=0)norm=norm.substring(1).trim();
  String lower=norm.toLowerCase(Locale.ROOT);
  return lower.length()==norm.length()&&lower.startsWith(base)?norm.substring(0,base.length()):base;
 }
 /** Whole percent for chart labels ("57%"), rounded half up like percent(). */
 static String whole(double rate){return Double.isNaN(rate)?"―":(long)Math.floor(rate*100+0.5)+"%";}
 /** A wins-minus-losses count with its sign ("+3", "−4", "±0"). */
 static String signed(int n){return n>0?"+"+n:n<0?"−"+(-n):"±0";}
 /** Rounded half up to one decimal, so Android and iOS always print the same value. */
 static String percent(double rate){return Double.isNaN(rate)?"―":String.format(Locale.US,"%.1f%%",Math.floor(rate*1000+0.5)/10);}
 /** The user's result in words. */
 static String resultWord(int result){return result==WIN?"勝ち":result==LOSS?"負け":result==DRAW?"引き分け":"結果なし";}
}
