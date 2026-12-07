package com.presentsoft.shogi3minutes;

import java.util.*;

/**
 * Personal results computed from imported records. A game counts as "mine" when exactly one of its
 * player fields names one of the user's account names. Win rate = wins / (wins + losses); draws,
 * aborted games and records without a result are listed separately and never counted as wins or losses.
 */
final class KifuStats {
 static final int WIN=1,LOSS=-1,DRAW=0,OTHER=2;
 static final int ROLLING=20;
 static final String[] BUCKETS={"〜40","41-60","61-80","81-100","101-120","121-140","141-160","161〜"};
 static int bucket(int moves){if(moves<=40)return 0;if(moves>160)return 7;return (moves-41)/20+1;}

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
  final KifuLibrary.Entry entry;final KifuParser.Game game;final int side,result;
  Mine(KifuLibrary.Entry entry,int side){
   this.entry=entry;game=entry.game;this.side=side;
   int w=game.winnerSide();
   result=game.outcome==KifuParser.DRAW?DRAW:w==0?OTHER:w==side?WIN:LOSS;
  }
  String opponent(){return game.player(-side);}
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
 int imported,unmatched,bothMatched,filteredOut;
 final List<Mine> mine=new ArrayList<>();          // newest first
 final Tally all=new Tally(),sente=new Tally(),gote=new Tally(),uwate=new Tally(),shitate=new Tally();
 final int[] winBuckets=new int[BUCKETS.length],lossBuckets=new int[BUCKETS.length];
 MoveSummary winMoves=new MoveSummary(),lossMoves=new MoveSummary();
 final LinkedHashMap<String,Integer> winReasons=new LinkedHashMap<>(),lossReasons=new LinkedHashMap<>();
 final LinkedHashMap<String,Tally> groups=new LinkedHashMap<>();
 /** Chronological decided games: rolling win rate over the last ROLLING games and the cumulative rate. */
 double[] rolling=new double[0],cumulative=new double[0];
 String firstDate="",lastDate="";

 private KifuStats(List<String> accounts,String filter){this.accounts=accounts;this.filter=filter==null?"":filter;}

 /** Which side of the game is the user: BLACK, WHITE, 0 for none, 2 when both fields match. */
 static int side(KifuParser.Game g,List<String> accounts){
  boolean b=false,w=false;
  for(String a:accounts){String norm=KifuParser.normalizeName(a),base=KifuParser.baseName(a);if(KifuParser.sameAccount(g,KifuParser.BLACK,norm,base))b=true;if(KifuParser.sameAccount(g,KifuParser.WHITE,norm,base))w=true;}
  return b&&w?2:b?KifuParser.BLACK:w?KifuParser.WHITE:0;
 }
 static boolean accepts(KifuParser.Game g,String filter){
  if(filter==null||filter.isEmpty())return true;
  if(filter.startsWith("site:"))return (g.service.isEmpty()?"サイト不明":g.service).equals(filter.substring(5));
  if(filter.startsWith("event:"))return g.group().equals(filter.substring(6));
  return true;
 }
 static String filterLabel(String filter){
  if(filter==null||filter.isEmpty())return "すべての棋譜";
  return filter.substring(filter.indexOf(':')+1);
 }

 /** Entries in display order: newest first (date, then import order). */
 static List<KifuLibrary.Entry> newestFirst(List<KifuLibrary.Entry> entries){
  ArrayList<KifuLibrary.Entry> list=new ArrayList<>(entries);
  list.sort((a,b)->{int c=Long.compare(b.sortKey(),a.sortKey());return c!=0?c:Long.compare(b.serial,a.serial);});
  return list;
 }

 static KifuStats compute(List<KifuLibrary.Entry> entries,List<String> accounts,String filter){
  KifuStats s=new KifuStats(accounts,filter);s.imported=entries.size();
  ArrayList<Integer> wins=new ArrayList<>(),losses=new ArrayList<>();
  HashMap<String,Integer> winReasons=new HashMap<>(),lossReasons=new HashMap<>();HashMap<String,Tally> groups=new HashMap<>();
  for(KifuLibrary.Entry e:newestFirst(entries)){
   KifuParser.Game g=e.game;
   if(!accepts(g,s.filter)){s.filteredOut++;continue;}
   int side=side(g,accounts);
   if(side==0){s.unmatched++;continue;}
   if(side==2){s.bothMatched++;continue;}
   Mine m=new Mine(e,side);s.mine.add(m);s.all.add(m.result);
   if(g.handicap)(side==KifuParser.WHITE?s.uwate:s.shitate).add(m.result);
   else (side==KifuParser.BLACK?s.sente:s.gote).add(m.result);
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
  return s;
 }
 private static void sortCounts(Map<String,Integer> in,LinkedHashMap<String,Integer> out){
  ArrayList<Map.Entry<String,Integer>> list=new ArrayList<>(in.entrySet());
  list.sort((a,b)->{int c=Integer.compare(b.getValue(),a.getValue());return c!=0?c:a.getKey().compareTo(b.getKey());});
  for(Map.Entry<String,Integer> e:list)out.put(e.getKey(),e.getValue());
 }

 /** Player names in the library by frequency (rank decorations removed), to suggest the user's accounts. */
 static List<Map.Entry<String,Integer>> candidateNames(List<KifuLibrary.Entry> entries){
  HashMap<String,Integer> counts=new HashMap<>();HashMap<String,String> display=new HashMap<>();
  for(KifuLibrary.Entry e:entries)for(String raw:new String[]{e.game.black,e.game.white}){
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
  String base=KifuParser.baseName(raw),norm=java.text.Normalizer.normalize(KifuParser.trim(raw),java.text.Normalizer.Form.NFKC);
  while(!norm.isEmpty()&&"▲△☗☖".indexOf(norm.charAt(0))>=0)norm=KifuParser.trim(norm.substring(1));
  String lower=norm.toLowerCase(Locale.ROOT);
  return lower.length()==norm.length()&&lower.startsWith(base)?norm.substring(0,base.length()):base;
 }
 static String percent(double rate){return Double.isNaN(rate)?"―":String.format(Locale.US,"%.1f%%",rate*100);}
}
