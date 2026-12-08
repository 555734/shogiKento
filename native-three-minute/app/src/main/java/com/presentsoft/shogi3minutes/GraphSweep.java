package com.presentsoft.shogi3minutes;
import java.util.*;
/**
 * Fills the evaluation graph for the whole displayed study line: every position from the first to the last
 * gets a fixed-budget AI score, in order. The current position is left to the live (continuous) analysis.
 */
final class GraphSweep {
 /** The default match budget (Lv.8): 50,000 nodes with a 750ms cap per position, one candidate. */
 static final int NODES=50000,MILLIS=750;
 private GraphSweep(){}
 /** Identity set: two plies can share a board, but each graph point is scored on its own. */
 static Set<EvaluationHistory.Point> newSkipped(){return Collections.newSetFromMap(new IdentityHashMap<>());}
 /** First position of the displayed line without a score, from the first ply; skips the cursor and positions that cannot be evaluated. */
 static int next(EvaluationHistory h,Set<EvaluationHistory.Point> skipped){
  for(int i=0;i<h.points.size();i++){EvaluationHistory.Point p=h.points.get(i);if(p.score==null&&i!=h.cursor&&!skipped.contains(p))return i;}
  return -1;
 }
 /** {positions with a graph score or known to have none, positions in the displayed line}. */
 static int[] progress(EvaluationHistory h,Set<EvaluationHistory.Point> skipped){
  int done=0;for(EvaluationHistory.Point p:h.points)if(p.score!=null||skipped.contains(p))done++;
  return new int[]{done,h.points.size()};
 }
 /** Side to move at index: the recorded side, otherwise alternating from the nearest earlier recorded side. */
 static int side(EvaluationHistory h,int index){
  int own=h.points.get(index).side;if(own==1||own==-1)return own;
  for(int j=index-1;j>=0;j--){int s=h.points.get(j).side;if(s==1||s==-1)return (index-j)%2==0?s:-s;}
  return (h.firstEdit+index)%2==0?1:-1;
 }
 /** The position at index with its side to move and ply, exactly as the live analysis would send it. */
 static ShogiGame position(EvaluationHistory h,int index){
  ShogiGame g=UsiPosition.studyPosition(h.points.get(index).key);g.movesPlayed=h.firstEdit+index;
  return StudyAnalysis.snapshot(g,side(h,index));
 }
 /** The score for a finished search, or null when it gives no legal scored candidate. */
 static EvaluationHistory.Score score(ShogiGame position,StudyAnalysis.Result result){
  if(result==null||result.candidates.isEmpty())return null;StudyAnalysis.Candidate best=result.candidates.get(0);
  return UsiPosition.legalMove(position,best.move)==null?null:EvaluationHistory.Score.from(best,position.turn);
 }
 /** A position with no legal move: checkmate is a terminal score, anything else has none. */
 static EvaluationHistory.Score terminal(ShogiGame position){return position.checked(position.turn)?new EvaluationHistory.Score(-position.turn,true,0):null;}
}
