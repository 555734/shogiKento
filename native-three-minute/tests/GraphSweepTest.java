package com.presentsoft.shogi3minutes;
import java.io.*;import java.nio.charset.StandardCharsets;import java.nio.file.*;import java.util.*;
/** The evaluation graph is filled for every position of the study line, first to last, through real USI pipes. */
public final class GraphSweepTest {
 static int checks;static void ok(boolean b,String s){checks++;if(!b)throw new AssertionError(s);}
 static String withoutPly(String sfen){return sfen.substring(0,sfen.lastIndexOf(' '));}
 /** One sweep step exactly as MainActivity runs it, with the engine call made synchronously. */
 static int step(EvaluationHistory h,Set<EvaluationHistory.Point> skipped,UsiProcess engine)throws Exception{
  int index=GraphSweep.next(h,skipped);if(index<0)return -1;EvaluationHistory.Point point=h.points.get(index);ShogiGame position;
  try{position=GraphSweep.position(h,index);}catch(IllegalArgumentException e){skipped.add(point);return index;}
  if(StudyAnalysis.invalid(position)!=null){skipped.add(point);return index;}
  if(position.legal(position.turn).isEmpty()){EvaluationHistory.Score end=GraphSweep.terminal(position);if(end!=null)point.score=end;else skipped.add(point);return index;}
  EvaluationHistory.Score score=GraphSweep.score(position,engine.analyze(UsiPosition.sfen(position),GraphSweep.NODES,GraphSweep.MILLIS,()->false,1));
  if(score==null)skipped.add(point);else if(point.score==null)point.score=score;return index;
 }
 public static void main(String[] args)throws Exception{
  KifRecord record=KifRecord.parse(Files.readString(Path.of(args[0]),StandardCharsets.UTF_8));String peer=Path.of(args[1]).toAbsolutePath().toString();
  EvaluationHistory h=new EvaluationHistory();h.load(record);Set<EvaluationHistory.Point> skipped=GraphSweep.newSkipped();
  ok(h.points.size()==80&&h.cursor==79,"record opens at its final position with 80 graph points");
  ok(GraphSweep.NODES==50000&&GraphSweep.MILLIS==750,"graph budget is the default match budget");
  ok(GraphSweep.next(h,skipped)==0,"sweep starts at the first position");ok(Arrays.equals(GraphSweep.progress(h,skipped),new int[]{0,80}),"progress starts at 0/80");
  // Answers: the first legal move for each position; ply 10 gets an illegal reply, which must not become a graph point.
  Path dir=Files.createTempDirectory("graph-sweep");StringBuilder answers=new StringBuilder();
  for(int i=0;i<h.points.size();i++){
   ShogiGame g=GraphSweep.position(h,i);ok(g.turn==(i%2==0?1:-1)&&GraphSweep.side(h,i)==g.turn,"side to move alternates from sente at ply "+i);
   String sfen=UsiPosition.sfen(g);ok(sfen.endsWith(" "+(i+1))&&withoutPly(sfen).startsWith(record.positions.get(i).split(" ")[0]+" "+(i%2==0?"b":"w")),"sfen carries board, side and ply "+i);
   List<ShogiGame.Move> legal=g.legal(g.turn);if(!legal.isEmpty())answers.append(withoutPly(sfen)).append('\t').append(i==10?"1a1b":UsiPosition.move(legal.get(0))).append('\n');
  }
  Files.writeString(dir.resolve("answers.tsv"),answers.toString(),StandardCharsets.UTF_8);
  List<Integer> order=new ArrayList<>();
  try(UsiProcess engine=new UsiProcess(peer,dir.toString())){for(int index;(index=step(h,skipped,engine))>=0;)order.add(index);}
  List<Integer> expected=new ArrayList<>();for(int i=0;i<79;i++)expected.add(i);
  ok(order.equals(expected),"every position from the first to the one before the cursor, in order, exactly once: "+order);
  List<String> requests=Files.readAllLines(dir.resolve("requests.txt"),StandardCharsets.UTF_8);ok(requests.size()==79,"one engine search per position, none for the cursor");
  for(int i=0;i<requests.size();i++){String[] r=requests.get(i).split("\t");ok(r[0].equals(UsiPosition.sfen(GraphSweep.position(h,i))),"request "+i+" is that position");ok(r[1].equals("go nodes 50000 movetime 750"),"fixed budget per position");}
  for(int i=0;i<79;i++){EvaluationHistory.Score s=h.points.get(i).score;if(i==10){ok(s==null&&skipped.contains(h.points.get(i)),"illegal engine reply gives no graph point");continue;}ok(s!=null&&!s.mate&&s.cp==i*10,"score of ply "+i+" turned into the sente view: "+(s==null?null:s.cp));}
  ok(h.points.get(79).score==null,"the current position is left to the live analysis");ok(GraphSweep.next(h,skipped)<0,"nothing left once the line is covered");
  ok(Arrays.equals(GraphSweep.progress(h,skipped),new int[]{79,80}),"progress counts scored and unscorable positions");
  // A live score is never replaced, and the cursor moving away hands the final position to the sweep.
  EvaluationHistory.Score live=new EvaluationHistory.Score(-123,false,0);h.points.get(3).score=live;ok(h.seek(3),"user moves to ply 3");
  ok(GraphSweep.next(h,skipped)==79,"final position is swept once the cursor leaves it");
  try(UsiProcess engine=new UsiProcess(peer,dir.toString())){ok(step(h,skipped,engine)==79,"terminal step");}
  EvaluationHistory.Score mate=h.points.get(79).score;ok(mate!=null&&mate.mate&&mate.graphValue()==2000,"checkmated gote gives a sente mate point without an engine search");
  ok(Files.readAllLines(dir.resolve("requests.txt")).size()==79,"no engine search for a checkmate");ok(h.points.get(3).score==live,"existing score kept");
  // A missing score earlier in the line is found again from the start.
  h.points.get(20).score=null;h.points.get(60).score=null;ok(GraphSweep.next(h,skipped)==20,"sweep resumes from the first missing position");
  // A free-editor board without a gote king cannot be evaluated and is skipped without a search.
  EvaluationHistory free=new EvaluationHistory();ShogiGame board=new ShogiGame();board.board[0][4]=0;free.reset(EvaluationHistory.key(new ShogiGame()));free.side(1);free.advance(EvaluationHistory.key(board));free.side(-1);ok(free.seek(0),"cursor back to the start");
  Set<EvaluationHistory.Point> none=GraphSweep.newSkipped();ok(GraphSweep.next(free,none)==1,"edited position pending");
  try(UsiProcess engine=new UsiProcess(peer,dir.toString())){ok(step(free,none,engine)==1&&free.points.get(1).score==null&&none.contains(free.points.get(1)),"kingless board skipped");}
  ok(GraphSweep.next(free,none)<0,"skipped board is not retried");
  // Repeated boards are separate graph points.
  EvaluationHistory twice=new EvaluationHistory();twice.reset("a -");twice.advance("b -");twice.advance("a -");ok(twice.points.size()==3,"repetition kept as its own ply");
  Set<EvaluationHistory.Point> one=GraphSweep.newSkipped();one.add(twice.points.get(0));ok(!one.contains(twice.points.get(2)),"skipping one ply never skips a repeated board elsewhere");
  System.out.println("PASS evaluation graph sweep: "+checks+" assertions; 79 searches for 80 positions (final checkmate needs none), first to last");
 }
}
