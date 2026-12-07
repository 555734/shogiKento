package com.presentsoft.shogi3minutes;

import java.util.*;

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
 static int bucket(int moves){if(moves<=40)return 0;if(moves>160)return 7;return (moves-41)/20+1;}

 /** One copied record of the archive with its metadata. */
 static final class Entry {
  final String id;final KifuParser.Game game;final long saved;
  Entry(String id,KifuParser.Game game,long saved){this.id=id;this.game=game;this.saved=saved;}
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
  return new Entry(r.id,g,r.created);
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

 private KifuStats(List<String> accounts,String filter){this.accounts=accounts;this.filter=filter==null?"":filter;}

 /** Which side of the game is the user: BLACK, WHITE, 0 for none, 2 when both fields match. */
 static int side(KifuParser.Game g,List<String> accounts){
  boolean b=false,w=false;
  for(String a:accounts){String norm=KifuParser.normalizeName(a),base=KifuParser.baseName(a);if(KifuParser.sameAccount(g,KifuParser.BLACK,norm,base))b=true;if(KifuParser.sameAccount(g,KifuParser.WHITE,norm,base))w=true;}
  return b&&w?2:b?KifuParser.BLACK:w?KifuParser.WHITE:0;
 }
 static String siteOf(KifuParser.Game g){return g.service.isEmpty()?"サイト不明":g.service;}
 static boolean accepts(KifuParser.Game g,String filter){
  if(filter==null||filter.isEmpty())return true;
  if(filter.startsWith("site:"))return siteOf(g).equals(filter.substring(5));
  if(filter.startsWith("event:"))return g.group().equals(filter.substring(6));
  return true;
 }
 static String filterLabel(String filter){return filter==null||filter.isEmpty()?"すべての棋譜":filter.substring(filter.indexOf(':')+1);}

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
   KifuParser.Game g=e.game;
   if(!accepts(g,s.filter)){s.filteredOut++;continue;}
   s.listed.add(e);
   int side=side(g,accounts);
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
  return s;
 }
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
 static String percent(double rate){return Double.isNaN(rate)?"―":String.format(Locale.US,"%.1f%%",rate*100);}
 /** The user's result in words. */
 static String resultWord(int result){return result==WIN?"勝ち":result==LOSS?"負け":result==DRAW?"引き分け":"結果なし";}
}
