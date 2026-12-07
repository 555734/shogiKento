package com.presentsoft.shogi3minutes;

import android.content.Context;
import android.graphics.*;
import android.view.*;
import java.util.*;

/**
 * Charts of the user's results drawn natively in a 400-unit-wide space (scaled to the view width):
 * win rate, sente/gote, the number of moves of losses and wins, how games ended, the win-rate trend,
 * per event, and the list of copied records. Sits in a ScrollView of RecordAnalysisActivity.
 */
final class AnalysisView extends View {
 interface Listener {void accounts();void group(String group);void game(KifuStats.Entry entry,int side);}
 static final int WIN=0xff338ced,LOSS=0xffe76624,NEUTRAL=0xff8f8a84,TRACK=0xff4a3c36,CARD=0xff241815,GRID=0xff47362f,BASE=0xffa99c90;
 static final int INK=0xfff6f1ea,INK2=0xffcac4bb,HEAD=0xffffe3ae;
 static final float L=4,R=396,SUMMARY_H=128,MOVES_H=206,TREND_H=178,ROW=34,GROUP_ROW=23,EMPTY_H=150;
 static final int MAX_GROUPS=12,MAX_REASONS=6;

 final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
 final Listener listener;
 KifuStats stats;List<String> accounts=Collections.emptyList();boolean loaded;String message="";int withoutText;
 float scale=1,contentHeight=EMPTY_H+8,ySummary,ySides,yMoves,yReasons,yTrend,yGroups,yList,listTop;int reasonRows;
 final ArrayList<String> groupNames=new ArrayList<>();
 int[] listedSide=new int[0];
 private final GestureDetector taps;

 AnalysisView(Context context,Listener listener){
  super(context);this.listener=listener;setFocusable(true);
  taps=new GestureDetector(context,new GestureDetector.SimpleOnGestureListener(){
   @Override public boolean onDown(MotionEvent e){return true;}
   @Override public boolean onSingleTapUp(MotionEvent e){tap(e.getX()/scale,e.getY()/scale);return true;}
  });
 }
 void show(KifuStats stats,List<String> accounts,int withoutText){
  this.stats=stats;this.accounts=accounts;this.withoutText=withoutText;loaded=true;
  listedSide=new int[stats.listed.size()];for(int i=0;i<listedSide.length;i++)listedSide[i]=KifuStats.side(stats.listed.get(i).game,accounts);
  layout();setContentDescription(summaryText());requestLayout();invalidate();
 }
 void showMessage(String text){message=text;loaded=false;stats=null;layout();setContentDescription(text);requestLayout();invalidate();}
 String summaryText(){
  if(stats==null)return message;
  if(stats.mine.isEmpty())return accounts.isEmpty()?"自分のアカウント名が未設定です":"選んだ名前の対局が見つかりません";
  return "自分の対局"+stats.mine.size()+"局、"+stats.all.wins+"勝"+stats.all.losses+"敗、勝率"+KifuStats.percent(stats.all.rate());
 }

 // ------------------------------------------------------------------ layout and touch

 void layout(){
  float y=8;
  if(stats==null||stats.records==0){contentHeight=y+EMPTY_H+8;return;}
  ySummary=y;y+=SUMMARY_H+8;
  if(!stats.mine.isEmpty()){
   ySides=y;y+=36+2*26+8;
   yMoves=y;y+=MOVES_H+8;
   reasonRows=Math.max(1,Math.max(Math.min(MAX_REASONS,stats.lossReasons.size()),Math.min(MAX_REASONS,stats.winReasons.size())));
   yReasons=y;y+=44+reasonRows*20+8;
   yTrend=y;y+=TREND_H+8;
   groupNames.clear();for(String g:stats.groups.keySet()){if(groupNames.size()==MAX_GROUPS)break;groupNames.add(g);}
   yGroups=y;y+=40+groupNames.size()*GROUP_ROW+(stats.groups.size()>MAX_GROUPS?14:0)+8;
  }
  yList=y;listTop=y+38;y=listTop+Math.max(1,stats.listed.size())*ROW+12;
  contentHeight=y+8;
 }
 @Override protected void onMeasure(int w,int h){int width=MeasureSpec.getSize(w);scale=width/400f;setMeasuredDimension(width,Math.round(contentHeight*scale));}
 @Override public boolean onTouchEvent(MotionEvent e){return taps.onTouchEvent(e)||super.onTouchEvent(e);}
 /** x and y in the 400-unit space. */
 void tap(float x,float y){
  if(stats==null||stats.records==0)return;
  if(y>=ySummary&&y<=ySummary+SUMMARY_H){if(stats.mine.isEmpty())listener.accounts();return;}
  if(!stats.mine.isEmpty()&&y>=yGroups+36&&y<yGroups+36+groupNames.size()*GROUP_ROW){int i=(int)((y-yGroups-36)/GROUP_ROW);if(i>=0&&i<groupNames.size())listener.group(groupNames.get(i));return;}
  if(y>=listTop&&!stats.listed.isEmpty()){int i=(int)((y-listTop)/ROW);if(i>=0&&i<stats.listed.size())listener.game(stats.listed.get(i),listedSide[i]);}
 }
 /** Content y of a list row, for tests. */
 float rowY(int index){return listTop+index*ROW+ROW/2;}

 // ------------------------------------------------------------------ drawing

 @Override protected void onDraw(Canvas c){
  super.onDraw(c);c.save();c.scale(scale,scale);
  if(stats==null||stats.records==0)drawEmpty(c,8);
  else{
   drawSummary(c,ySummary);
   if(!stats.mine.isEmpty()){drawSides(c,ySides);drawMoves(c,yMoves);drawReasons(c,yReasons);drawTrend(c,yTrend);drawGroups(c,yGroups);}
   Rect clip=c.getClipBounds();drawList(c,yList,clip.top,clip.bottom);
  }
  c.restore();
 }
 private void card(Canvas c,float y,float h,String title){
  paint.reset();paint.setAntiAlias(true);paint.setColor(CARD);RectF r=new RectF(L,y,R,y+h);c.drawRoundRect(r,10,10,paint);
  paint.setStyle(Paint.Style.STROKE);paint.setStrokeWidth(.8f);paint.setColor(0x66d8b46a);c.drawRoundRect(r,10,10,paint);
  if(title!=null)text(c,title,14,y+20,12,HEAD,Paint.Align.LEFT,true);
 }
 private void drawEmpty(Canvas c,float y){
  card(c,y,EMPTY_H,loaded?"コピーした棋譜がまだありません":"成績分析");
  if(!loaded){text(c,message,200,y+80,11,INK,Paint.Align.CENTER,false);return;}
  String[] lines={"ホームの「棋譜を貼り付け」から将棋ウォーズ・将棋倶楽部24・","81道場・将棋クエスト・lishogiなどの棋譜を取り込むと、","棋譜に載っている名前から自分の勝率・手数・先後を集計します。","","アプリ内の対局は集計に含みません。"};
  for(int i=0;i<lines.length;i++)text(c,lines[i],16,y+48+i*18,10,i<3?INK:INK2,Paint.Align.LEFT,false);
  if(withoutText>0)text(c,"本文のない以前の記録 "+withoutText+"件は分析できません",16,y+EMPTY_H-12,8.5f,INK2,Paint.Align.LEFT,false);
 }
 private void drawSummary(Canvas c,float y){
  card(c,y,SUMMARY_H,null);KifuStats s=stats;
  String who=accounts.isEmpty()?"自分の名前：未設定":"自分："+String.join("、",accounts);
  text(c,fit(who,10.5f,372,true),14,y+19,10.5f,accounts.isEmpty()?HEAD:INK,Paint.Align.LEFT,true);
  StringBuilder scope=new StringBuilder(KifuStats.filterLabel(s.filter)).append("・コピーした棋譜").append(s.records).append("局");
  if(!s.filter.isEmpty())scope.append("（対象").append(s.records-s.filteredOut).append("局）");
  scope.append("・自分の対局").append(s.mine.size()).append("局");
  text(c,fit(scope.toString(),8.5f,372,false),14,y+34,8.5f,INK2,Paint.Align.LEFT,false);
  if(s.mine.isEmpty()){
   text(c,accounts.isEmpty()?"自分のアカウント名を選んでください":"選んだ名前の対局が見つかりません",200,y+70,14,Color.WHITE,Paint.Align.CENTER,true);
   text(c,"ここをタップ、または上の「自分の名前」から設定",200,y+92,9.5f,INK2,Paint.Align.CENTER,false);
   if(!accounts.isEmpty())text(c,"名前が一致しない棋譜 "+s.unmatched+"局"+(s.bothMatched>0?"・先後とも一致 "+s.bothMatched+"局":""),200,y+110,8.5f,INK2,Paint.Align.CENTER,false);
   return;
  }
  text(c,"勝率",14,y+55,10,INK2,Paint.Align.LEFT,false);
  text(c,KifuStats.percent(s.all.rate()),12,y+89,32,Color.WHITE,Paint.Align.LEFT,true);
  swatch(c,206,y+51,WIN);text(c,s.all.wins+"勝",216,y+58,16,Color.WHITE,Paint.Align.LEFT,true);
  swatch(c,282,y+51,LOSS);text(c,s.all.losses+"敗",292,y+58,16,Color.WHITE,Paint.Align.LEFT,true);
  text(c,"引分 "+s.all.draws+"・中断/結果なし "+s.all.other,206,y+76,8.5f,INK2,Paint.Align.LEFT,false);
  String excluded=(s.unmatched>0?"他人の棋譜 "+s.unmatched+"局":"")+(s.bothMatched>0?(s.unmatched>0?"・":"")+"先後とも自分 "+s.bothMatched+"局":"")+(s.duplicates>0?((s.unmatched>0||s.bothMatched>0)?"・":"")+"重複 "+s.duplicates+"局":"");
  if(!excluded.isEmpty())text(c,fit(excluded+"は対象外",8,180,false),206,y+89,8,INK2,Paint.Align.LEFT,false);
  float x0=14,x1=386,top=y+99,bottom=y+107;int total=s.all.games();
  // Thin segmented bar: wins | losses | draws and others, with a 1-unit surface gap between parts.
  int[] parts={s.all.wins,s.all.losses,s.all.draws+s.all.other},colors={WIN,LOSS,NEUTRAL};int segments=0;for(int p:parts)if(p>0)segments++;
  float gap=1,usable=(x1-x0)-gap*(segments-1),x=x0;
  for(int i=0;i<3;i++){if(parts[i]==0)continue;float w=usable*parts[i]/total;bar(c,x,top,x+w,bottom,colors[i]);x+=w+gap;}
  text(c,"勝率＝勝ち÷(勝ち＋負け)。引分・中断・結果の記載がない棋譜は除外",14,y+121,7.5f,INK2,Paint.Align.LEFT,false);
 }
 private void drawSides(Canvas c,float y){
  card(c,y,36+2*26,"先手・後手別の勝率");text(c,"線＝50%",386,y+20,7.5f,INK2,Paint.Align.RIGHT,false);
  meter(c,y+40,"▲ 先手",stats.sente);meter(c,y+66,"△ 後手",stats.gote);
 }
 private void meter(Canvas c,float y,String label,KifuStats.Tally t){
  text(c,label,14,y+9,11,Color.WHITE,Paint.Align.LEFT,true);
  float x0=92,x1=262;bar(c,x0,y+1,x1,y+11,TRACK);double rate=t.rate();
  if(!Double.isNaN(rate)&&rate>0)bar(c,x0,y+1,x0+(float)((x1-x0)*rate),y+11,WIN);
  paint.reset();paint.setColor(0xffe9e2d6);paint.setStrokeWidth(.8f);float mid=(x0+x1)/2;c.drawLine(mid,y-1,mid,y+13,paint);
  text(c,KifuStats.percent(rate),270,y+10,11.5f,Color.WHITE,Paint.Align.LEFT,true);
  text(c,t.games()==0?"対局なし":t.wins+"勝"+t.losses+"敗"+(t.draws+t.other>0?"他"+(t.draws+t.other):""),386,y+10,8.5f,INK2,Paint.Align.RIGHT,false);
 }
 private void drawMoves(Canvas c,float y){
  card(c,y,MOVES_H,"何手で負けたか・勝ったか（総手数）");legend(c,y+20);
  RectF chart=new RectF(36,y+38,386,y+148);
  int max=1;for(int i=0;i<KifuStats.BUCKETS.length;i++)max=Math.max(max,Math.max(stats.winBuckets[i],stats.lossBuckets[i]));
  int top=niceMax(max);gridY(c,chart,top);
  float group=chart.width()/KifuStats.BUCKETS.length,bw=Math.min(15,group/2-3);
  for(int i=0;i<KifuStats.BUCKETS.length;i++){
   float cx=chart.left+group*(i+.5f);
   column(c,cx-bw-1,cx-1,chart,stats.winBuckets[i],top,WIN);column(c,cx+1,cx+bw+1,chart,stats.lossBuckets[i],top,LOSS);
   text(c,KifuStats.BUCKETS[i],cx,chart.bottom+11,7,INK2,Paint.Align.CENTER,false);
  }
  text(c,"手",chart.right,chart.bottom+21,7,INK2,Paint.Align.RIGHT,false);
  KifuStats.MoveSummary l=stats.lossMoves,w=stats.winMoves;
  text(c,"負け "+l.count+"局："+(l.count==0?"―":"平均"+one(l.average)+"手・中央値"+one(l.median)+"手・最短"+l.min+"手"),14,y+182,9,Color.WHITE,Paint.Align.LEFT,false);
  text(c,"勝ち "+w.count+"局："+(w.count==0?"―":"平均"+one(w.average)+"手・中央値"+one(w.median)+"手・最長"+w.max+"手"),14,y+198,9,Color.WHITE,Paint.Align.LEFT,false);
 }
 private void column(Canvas c,float x0,float x1,RectF chart,int count,int top,int color){
  if(count<=0)return;float h=chart.height()*count/top,y0=chart.bottom-h;
  paint.reset();paint.setAntiAlias(true);paint.setColor(color);
  c.drawRoundRect(new RectF(x0,y0,x1,chart.bottom),1.6f,1.6f,paint);c.drawRect(x0,Math.max(y0,chart.bottom-1.6f),x1,chart.bottom,paint);
  text(c,""+count,(x0+x1)/2,y0-2.5f,7,INK,Paint.Align.CENTER,false);
 }
 private void drawReasons(Canvas c,float y){
  card(c,y,44+reasonRows*20,"終局の内訳");
  text(c,"負けた理由",14,y+37,9.5f,INK,Paint.Align.LEFT,true);swatch(c,72,y+30,LOSS);
  text(c,"勝った理由",206,y+37,9.5f,INK,Paint.Align.LEFT,true);swatch(c,264,y+30,WIN);
  reasons(c,14,y+44,stats.lossReasons,LOSS);reasons(c,206,y+44,stats.winReasons,WIN);
 }
 private void reasons(Canvas c,float x,float y,LinkedHashMap<String,Integer> counts,int color){
  if(counts.isEmpty()){text(c,"なし",x,y+12,9,INK2,Paint.Align.LEFT,false);return;}
  ArrayList<Map.Entry<String,Integer>> rows=new ArrayList<>(counts.entrySet());
  int max=rows.get(0).getValue(),shown=Math.min(MAX_REASONS,rows.size()),rest=0;
  for(int i=MAX_REASONS-1;i<rows.size()&&rows.size()>MAX_REASONS;i++)rest+=rows.get(i).getValue();
  for(int i=0;i<shown;i++){
   boolean folded=rows.size()>MAX_REASONS&&i==MAX_REASONS-1;String label=folded?"その他":rows.get(i).getKey();int n=folded?rest:rows.get(i).getValue();
   float row=y+i*20;text(c,fit(label,9.5f,52,false),x,row+11,9.5f,Color.WHITE,Paint.Align.LEFT,false);
   float b0=x+56,b1=x+150;bar(c,b0,row+3,b0+Math.max(2,(b1-b0)*n/(float)Math.max(max,1)),row+11,color);
   text(c,""+n,x+178,row+11,9.5f,INK,Paint.Align.RIGHT,false);
  }
 }
 private void drawTrend(Canvas c,float y){
  card(c,y,TREND_H,"勝率の推移（古い順）");int n=stats.rolling.length;
  float lx=200;paint.reset();paint.setAntiAlias(true);paint.setColor(WIN);paint.setStrokeWidth(1.8f);c.drawLine(lx,y+17,lx+14,y+17,paint);
  text(c,"直近"+KifuStats.ROLLING+"局",lx+17,y+20,8.5f,INK,Paint.Align.LEFT,false);
  paint.setColor(NEUTRAL);paint.setStrokeWidth(1.4f);paint.setPathEffect(new DashPathEffect(new float[]{3,2},0));c.drawLine(lx+72,y+17,lx+86,y+17,paint);paint.setPathEffect(null);
  text(c,"通算",lx+89,y+20,8.5f,INK,Paint.Align.LEFT,false);text(c,n+"局",386,y+20,8.5f,INK2,Paint.Align.RIGHT,false);
  RectF chart=new RectF(36,y+32,380,y+142);
  for(int p:new int[]{0,50,100}){
   float py=chart.bottom-chart.height()*p/100f;paint.reset();paint.setColor(p==50?BASE:GRID);paint.setStrokeWidth(.6f);
   if(p==50)paint.setPathEffect(new DashPathEffect(new float[]{2,2},0));c.drawLine(chart.left,py,chart.right,py,paint);paint.setPathEffect(null);
   text(c,p+"%",chart.left-3,py+3,7,INK2,Paint.Align.RIGHT,false);
  }
  if(n<2){text(c,"勝ち・負けが2局以上になると表示します",chart.centerX(),chart.centerY()+3,9,INK2,Paint.Align.CENTER,false);return;}
  c.save();c.clipRect(chart.left-2,chart.top-2,chart.right+2,chart.bottom+2);
  line(c,chart,stats.cumulative,NEUTRAL,1.4f,true);line(c,chart,stats.rolling,WIN,1.8f,false);c.restore();
  float lastX=chart.right,lastY=chart.bottom-chart.height()*(float)stats.rolling[n-1];
  paint.reset();paint.setAntiAlias(true);paint.setColor(CARD);c.drawCircle(lastX,lastY,3.6f,paint);paint.setColor(WIN);c.drawCircle(lastX,lastY,2.6f,paint);
  text(c,Math.round(stats.rolling[n-1]*100)+"%",Math.min(lastX,392),lastY<chart.top+12?lastY+12:lastY-6,8,INK,Paint.Align.RIGHT,true);
  text(c,"1局目"+(stats.firstDate.isEmpty()?"":" "+dateOnly(stats.firstDate)),chart.left,chart.bottom+12,7.5f,INK2,Paint.Align.LEFT,false);
  text(c,n+"局目"+(stats.lastDate.isEmpty()?"":" "+dateOnly(stats.lastDate)),chart.right,chart.bottom+12,7.5f,INK2,Paint.Align.RIGHT,false);
  text(c,"引分・中断・結果なしを除く。日時のない棋譜は保存した日時の順",chart.left,chart.bottom+27,7.5f,INK2,Paint.Align.LEFT,false);
 }
 private void line(Canvas c,RectF chart,double[] values,int color,float width,boolean dashed){
  Path path=new Path();int n=values.length;
  for(int i=0;i<n;i++){float x=chart.left+chart.width()*i/(n-1),y=chart.bottom-chart.height()*(float)values[i];if(i==0)path.moveTo(x,y);else path.lineTo(x,y);}
  paint.reset();paint.setAntiAlias(true);paint.setStyle(Paint.Style.STROKE);paint.setStrokeJoin(Paint.Join.ROUND);paint.setStrokeCap(Paint.Cap.ROUND);paint.setColor(color);paint.setStrokeWidth(width);
  if(dashed)paint.setPathEffect(new DashPathEffect(new float[]{3,2},0));c.drawPath(path,paint);paint.setPathEffect(null);paint.setStyle(Paint.Style.FILL);
 }
 private void drawGroups(Canvas c,float y){
  float h=40+groupNames.size()*GROUP_ROW+(stats.groups.size()>MAX_GROUPS?14:0);
  card(c,y,h,"棋戦別");text(c,"タップで絞り込み",386,y+20,7.5f,INK2,Paint.Align.RIGHT,false);
  for(int i=0;i<groupNames.size();i++){
   KifuStats.Tally t=stats.groups.get(groupNames.get(i));float row=y+38+i*GROUP_ROW;
   text(c,fit(groupNames.get(i),9.5f,150,false),14,row+10,9.5f,Color.WHITE,Paint.Align.LEFT,false);
   float x0=170,x1=262;bar(c,x0,row+2,x1,row+10,TRACK);double rate=t.rate();
   if(!Double.isNaN(rate)&&rate>0)bar(c,x0,row+2,x0+(float)((x1-x0)*rate),row+10,WIN);
   text(c,KifuStats.percent(rate),268,row+10,9.5f,Color.WHITE,Paint.Align.LEFT,true);
   text(c,t.wins+"勝"+t.losses+"敗"+(t.draws+t.other>0?"他"+(t.draws+t.other):""),386,row+10,8.5f,INK2,Paint.Align.RIGHT,false);
  }
  if(stats.groups.size()>MAX_GROUPS)text(c,"ほか"+(stats.groups.size()-MAX_GROUPS)+"件は「絞り込み」から選べます",14,y+h-6,8,INK2,Paint.Align.LEFT,false);
 }
 private void drawList(Canvas c,float y,float clipTop,float clipBottom){
  List<KifuStats.Entry> listed=stats.listed;float h=38+Math.max(1,listed.size())*ROW+12;card(c,y,h,"コピーした棋譜（新しい順）");
  text(c,"タップで詳細・検討",386,y+20,7.5f,INK2,Paint.Align.RIGHT,false);
  if(listed.isEmpty()){text(c,"この条件の棋譜はありません",200,listTop+18,9.5f,INK2,Paint.Align.CENTER,false);return;}
  int first=Math.max(0,(int)((clipTop-listTop)/ROW)-1),last=Math.min(listed.size()-1,(int)((clipBottom-listTop)/ROW)+1);
  for(int i=first;i<=last;i++){
   KifuParser.Game g=listed.get(i).game;int side=listedSide[i];float row=listTop+i*ROW;
   paint.reset();paint.setColor(0xff4a3a32);paint.setStrokeWidth(.5f);c.drawLine(14,row,386,row,paint);
   String badge;int color;
   if(side==KifuParser.BLACK||side==KifuParser.WHITE){int result=new KifuStats.Mine(listed.get(i),side).result;badge=result==KifuStats.WIN?"勝":result==KifuStats.LOSS?"負":result==KifuStats.DRAW?"分":"？";color=result==KifuStats.WIN?WIN:result==KifuStats.LOSS?LOSS:NEUTRAL;}
   else{badge="―";color=0xff3d302a;}
   paint.reset();paint.setAntiAlias(true);paint.setColor(color);c.drawRoundRect(new RectF(14,row+7,36,row+29),3,3,paint);
   text(c,badge,25,row+22.5f,12,Color.WHITE,Paint.Align.CENTER,true);
   text(c,fit((g.dateText.isEmpty()?"日時なし":g.dateText)+"  "+g.group(),8,250,false),44,row+14,8,INK2,Paint.Align.LEFT,false);
   String players=side==KifuParser.BLACK||side==KifuParser.WHITE?(side==KifuParser.BLACK?"▲先手":"△後手")+"（自分） vs "+name(g.player(-side)):"▲"+name(g.black)+"  △"+name(g.white);
   text(c,fit(players,10,250,true),44,row+28,10,Color.WHITE,Paint.Align.LEFT,true);
   text(c,g.moves+"手",386,row+15,9,Color.WHITE,Paint.Align.RIGHT,true);
   text(c,fit(g.outcome==KifuParser.UNKNOWN?"結果なし":g.reason,8,90,false),386,row+28,8,INK2,Paint.Align.RIGHT,false);
  }
 }
 private static String name(String s){return s==null||s.isEmpty()?"（名前なし）":s;}

 // ------------------------------------------------------------------ small helpers

 private void gridY(Canvas c,RectF chart,int top){
  for(int i=0;i<=4;i++){
   float py=chart.bottom-chart.height()*i/4;paint.reset();paint.setColor(i==0?BASE:GRID);paint.setStrokeWidth(i==0?.8f:.5f);c.drawLine(chart.left,py,chart.right,py,paint);
   if(i%2==0&&top*i%4==0)text(c,String.valueOf(top*i/4),chart.left-3,py+3,7,INK2,Paint.Align.RIGHT,false);
  }
 }
 private void legend(Canvas c,float baseline){
  swatch(c,300,baseline-7,WIN);text(c,"勝ち",310,baseline,8.5f,INK,Paint.Align.LEFT,false);
  swatch(c,346,baseline-7,LOSS);text(c,"負け",356,baseline,8.5f,INK,Paint.Align.LEFT,false);
 }
 private void swatch(Canvas c,float x,float y,int color){paint.reset();paint.setAntiAlias(true);paint.setColor(color);c.drawRoundRect(new RectF(x,y,x+7,y+7),1.2f,1.2f,paint);}
 private void bar(Canvas c,float x0,float y0,float x1,float y1,int color){if(x1<=x0)return;paint.reset();paint.setAntiAlias(true);paint.setColor(color);float r=Math.min(1.6f,(x1-x0)/2);c.drawRoundRect(new RectF(x0,y0,x1,y1),r,r,paint);}
 static int niceMax(int max){int[] steps={1,2,4,8,12,16,20,40,60,80,100,200,400,600,800,1000};for(int s:steps)if(s>=max)return s;return ((max+399)/400)*400;}
 private static String one(double x){return Math.abs(x-Math.rint(x))<1e-9?String.valueOf((long)Math.rint(x)):String.format(Locale.US,"%.1f",x);}
 private static String dateOnly(String s){int i=s.indexOf(' ');return i<0?s:s.substring(0,i);}
 private void text(Canvas c,String s,float x,float y,float size,int color,Paint.Align align,boolean bold){
  paint.reset();paint.setAntiAlias(true);paint.setTextSize(size);paint.setColor(color);paint.setTypeface(bold?Fonts.bold:Fonts.medium);
  paint.setTextAlign(align);c.drawText(s,x,y,paint);
 }
 private String fit(String s,float size,float width,boolean bold){
  paint.reset();paint.setTextSize(size);paint.setTypeface(bold?Fonts.bold:Fonts.medium);
  if(paint.measureText(s)<=width)return s;
  int n=s.length();while(n>1&&paint.measureText(s.substring(0,n)+"…")>width)n--;return s.substring(0,n)+"…";
 }
}
