package com.presentsoft.shogi3minutes;

import android.content.Context;
import android.graphics.*;
import android.view.*;
import java.util.*;

/**
 * Charts of the user's results drawn natively in a 400-unit-wide space (scaled to the view width), in
 * sections: the overall record (win-rate donut, key numbers, plain-language takeaways), recent form
 * (last 20 results, wins-minus-losses line, win-rate trend, per month), how games are won and lost
 * (sente/gote donuts, moves of losses and wins, how games ended), opponents and timing (opponent
 * strength, time of day, weekday, openings), per event, and the list of copied records. Sits in a
 * ScrollView of RecordAnalysisActivity. iOS draws the same cards in RecordAnalysisView.swift.
 */
final class AnalysisView extends View {
 interface Listener {void accounts();void group(String group);void game(KifuStats.Entry entry,int side);}
 static final int WIN=0xff338ced,LOSS=0xffe76624,NEUTRAL=0xff8f8a84,TRACK=0xff4a3c36,CARD=0xff241815,GRID=0xff47362f,BASE=0xffa99c90;
 static final int INK=0xfff6f1ea,INK2=0xffcac4bb,HEAD=0xffffe3ae;
 static final float L=4,R=396,SUMMARY_H=170,EMPTY_SUMMARY_H=128,FORM_H=80,BALANCE_H=176,TREND_H=178,MONTH_H=172,SIDES_H=138,TIME_H=164;
 static final float ROW=34,GROUP_ROW=23,RATE_ROW=22,MOVE_ROW=17,INSIGHT_LINE=15,HEADER=26,EMPTY_H=150;
 static final int MAX_GROUPS=12,MAX_REASONS=6,MAX_OPENINGS=8;
 static final float FORM_TOP=34,FORM_CELL=20;

 final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
 final Listener listener;
 KifuStats stats;List<String> accounts=Collections.emptyList();boolean loaded;String message="";int withoutText;
 float scale=1,contentHeight=EMPTY_H+8,summaryH;
 float ySummary,yInsights,yForm,yBalance,yTrend,yMonths,ySides,yMoves,yReasons,yStrength,yTime,yOpenings,yGroups,yList,listTop;
 int reasonRows;float insightsH,movesH,openingsH;
 final ArrayList<String> insightLines=new ArrayList<>();
 final ArrayList<float[]> headerY=new ArrayList<>();final ArrayList<String> headerText=new ArrayList<>();
 final ArrayList<String> groupNames=new ArrayList<>(),openingNames=new ArrayList<>();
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
  return "自分の対局"+stats.mine.size()+"局、"+stats.all.wins+"勝"+stats.all.losses+"敗、勝率"+KifuStats.percent(stats.all.rate())+"。"+String.join("",stats.insights());
 }

 // ------------------------------------------------------------------ layout and touch

 private float header(float y,String text){headerY.add(new float[]{y});headerText.add(text);return y+HEADER;}
 boolean hasTimes(){for(KifuStats.Tally t:stats.weekdays)if(t.games()>0)return true;return false;}
 void layout(){
  float y=8;headerY.clear();headerText.clear();
  if(stats==null||stats.records==0){contentHeight=y+EMPTY_H+8;return;}
  KifuStats s=stats;boolean mine=!s.mine.isEmpty();
  summaryH=mine?SUMMARY_H:EMPTY_SUMMARY_H;ySummary=y;y+=summaryH+8;
  if(mine){
   insightLines.clear();List<String> insights=s.insights();
   if(insights.isEmpty())insightLines.add("・対局が増えると、ここに傾向をまとめます。");
   for(String line:insights){List<String> parts=wrap("・"+line,9.5f,368,false);for(int i=0;i<parts.size();i++)insightLines.add(i==0?parts.get(i):"　"+parts.get(i));}
   insightsH=34+insightLines.size()*INSIGHT_LINE+4;yInsights=y;y+=insightsH+8;
   y=header(y,"最近の調子");
   yForm=y;y+=FORM_H+8;
   yBalance=y;y+=BALANCE_H+8;
   yTrend=y;y+=TREND_H+8;
   if(!s.months.isEmpty()){yMonths=y;y+=MONTH_H+8;}
   y=header(y,"勝ち方・負け方");
   ySides=y;y+=SIDES_H+8;
   movesH=50+KifuStats.BUCKETS.length*MOVE_ROW+40;yMoves=y;y+=movesH+8;
   reasonRows=Math.max(1,Math.max(Math.min(MAX_REASONS,s.lossReasons.size()),Math.min(MAX_REASONS,s.winReasons.size())));
   yReasons=y;y+=44+reasonRows*20+8;
   if(s.compared>0||hasTimes()||!s.openings.isEmpty()){
    y=header(y,"相手・時間帯・戦型");
    if(s.compared>0){yStrength=y;y+=52+3*RATE_ROW+6+8;}
    if(hasTimes()){yTime=y;y+=TIME_H+8;}
    if(!s.openings.isEmpty()){
     openingNames.clear();for(String o:s.openings.keySet()){if(openingNames.size()==MAX_OPENINGS)break;openingNames.add(o);}
     openingsH=52+openingNames.size()*RATE_ROW+(s.openings.size()>MAX_OPENINGS?14:0)+4;yOpenings=y;y+=openingsH+8;
    }
   }
   y=header(y,"棋戦別・棋譜一覧");
   groupNames.clear();for(String g:s.groups.keySet()){if(groupNames.size()==MAX_GROUPS)break;groupNames.add(g);}
   yGroups=y;y+=40+groupNames.size()*GROUP_ROW+(s.groups.size()>MAX_GROUPS?14:0)+8;
  }
  yList=y;listTop=y+38;y=listTop+Math.max(1,s.listed.size())*ROW+12;
  contentHeight=y+8;
 }
 @Override protected void onMeasure(int w,int h){int width=MeasureSpec.getSize(w);scale=width/400f;setMeasuredDimension(width,Math.round(contentHeight*scale));}
 @Override public boolean onTouchEvent(MotionEvent e){return taps.onTouchEvent(e)||super.onTouchEvent(e);}
 /** x and y in the 400-unit space. */
 void tap(float x,float y){
  if(stats==null||stats.records==0)return;
  if(y>=ySummary&&y<=ySummary+summaryH){if(stats.mine.isEmpty())listener.accounts();return;}
  if(!stats.mine.isEmpty()){
   if(y>=yForm+FORM_TOP-4&&y<=yForm+FORM_TOP+FORM_CELL+4){int i=formIndex(x);if(i>=0){KifuStats.Mine m=stats.recent.get(i);listener.game(m.entry,m.side);}return;}
   if(y>=yGroups+36&&y<yGroups+36+groupNames.size()*GROUP_ROW){int i=(int)((y-yGroups-36)/GROUP_ROW);if(i>=0&&i<groupNames.size())listener.group(groupNames.get(i));return;}
  }
  if(y>=listTop&&!stats.listed.isEmpty()){int i=(int)((y-listTop)/ROW);if(i>=0&&i<stats.listed.size())listener.game(stats.listed.get(i),listedSide[i]);}
 }
 /** Width of one square of the results strip and its left edge. */
 static float formWidth(){return (372-(KifuStats.RECENT-1)*2f)/KifuStats.RECENT;}
 static float formX(int i){return 14+i*(formWidth()+2);}
 int formIndex(float x){if(stats==null)return -1;for(int i=0;i<stats.recent.size();i++)if(x>=formX(i)-1&&x<=formX(i)+formWidth()+1)return i;return -1;}
 /** Content y of a list row, for tests. */
 float rowY(int index){return listTop+index*ROW+ROW/2;}
 /** Content x and y of a square of the results strip, for tests. */
 float[] formCenter(int index){return new float[]{formX(index)+formWidth()/2,yForm+FORM_TOP+FORM_CELL/2};}

 // ------------------------------------------------------------------ drawing

 @Override protected void onDraw(Canvas c){
  super.onDraw(c);c.save();c.scale(scale,scale);
  if(stats==null||stats.records==0)drawEmpty(c,8);
  else{
   drawSummary(c,ySummary);
   if(!stats.mine.isEmpty()){
    for(int i=0;i<headerY.size();i++)text(c,headerText.get(i),10,headerY.get(i)[0]+17,11.5f,HEAD,Paint.Align.LEFT,true);
    drawInsights(c,yInsights);drawForm(c,yForm);drawBalance(c,yBalance);drawTrend(c,yTrend);if(!stats.months.isEmpty())drawMonths(c,yMonths);
    drawSides(c,ySides);drawMoves(c,yMoves);drawReasons(c,yReasons);
    if(stats.compared>0)drawStrength(c,yStrength);if(hasTimes())drawTimes(c,yTime);if(!stats.openings.isEmpty())drawOpenings(c,yOpenings);
    drawGroups(c,yGroups);
   }
   Rect clip=c.getClipBounds();drawList(c,yList,clip.top,clip.bottom);
  }
  c.restore();
 }
 private void card(Canvas c,float y,float h,String title){
  paint.reset();paint.setAntiAlias(true);paint.setColor(CARD);RectF r=new RectF(L,y,R,y+h);c.drawRoundRect(r,10,10,paint);
  paint.setStyle(Paint.Style.STROKE);paint.setStrokeWidth(.8f);paint.setColor(0x66d8b46a);c.drawRoundRect(r,10,10,paint);
  if(title!=null)text(c,title,14,y+20,12,HEAD,Paint.Align.LEFT,true);
 }
 private void subtitle(Canvas c,float y,String s){text(c,fit(s,8.5f,372,false),14,y+35,8.5f,INK2,Paint.Align.LEFT,false);}
 private void drawEmpty(Canvas c,float y){
  card(c,y,EMPTY_H,loaded?"コピーした棋譜がまだありません":"成績分析");
  if(!loaded){text(c,message,200,y+80,11,INK,Paint.Align.CENTER,false);return;}
  String[] lines={"ホームの「棋譜を貼り付け」から将棋ウォーズ・将棋倶楽部24・","81道場・将棋クエスト・lishogiなどの棋譜を取り込むと、","棋譜に載っている名前から自分の勝率・手数・先後を集計します。","","アプリ内の対局は集計に含みません。"};
  for(int i=0;i<lines.length;i++)text(c,lines[i],16,y+48+i*18,10,i<3?INK:INK2,Paint.Align.LEFT,false);
  if(withoutText>0)text(c,"本文のない以前の記録 "+withoutText+"件は分析できません",16,y+EMPTY_H-12,8.5f,INK2,Paint.Align.LEFT,false);
 }

 // ---- overall record

 private void drawSummary(Canvas c,float y){
  card(c,y,summaryH,null);KifuStats s=stats;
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
  // Donut of wins and losses (the win rate's own denominator), the rate in its centre.
  donut(c,68,y+92,38,11,s.all);
  text(c,KifuStats.percent(s.all.rate()),68,y+96,15,Color.WHITE,Paint.Align.CENTER,true);
  text(c,"勝率",68,y+109,8,INK2,Paint.Align.CENTER,false);
  swatch(c,132,y+56,WIN);text(c,s.all.wins+"勝",142,y+64,18,Color.WHITE,Paint.Align.LEFT,true);
  float lx=148+textWidth(s.all.wins+"勝",18,true);swatch(c,lx,y+56,LOSS);text(c,s.all.losses+"敗",lx+10,y+64,18,Color.WHITE,Paint.Align.LEFT,true);
  text(c,"引分 "+s.all.draws+"・中断/結果なし "+s.all.other,132,y+80,8.5f,INK2,Paint.Align.LEFT,false);
  String streak=s.streak>0?s.streak+"連勝中":s.streak<0?(-s.streak)+"連敗中":"なし";
  chip(c,132,y+90,"直近"+KifuStats.LAST+"局",s.last.decided()==0?"―":KifuStats.percent(s.last.rate()),s.last.decided()==0?"":s.last.wins+"勝"+s.last.losses+"敗");
  chip(c,196,y+90,"いま",streak,"");
  chip(c,260,y+90,"最長連勝",s.longestWins+"局","");
  chip(c,324,y+90,"最長連敗",s.longestLosses+"局","");
  String excluded=(s.unmatched>0?"他人の棋譜 "+s.unmatched+"局":"")+(s.bothMatched>0?(s.unmatched>0?"・":"")+"先後とも自分 "+s.bothMatched+"局":"")+(s.duplicates>0?((s.unmatched>0||s.bothMatched>0)?"・":"")+"重複 "+s.duplicates+"局":"");
  if(!excluded.isEmpty())text(c,fit(excluded+"は対象外",8,372,false),14,y+summaryH-22,8,INK2,Paint.Align.LEFT,false);
  text(c,"勝率＝勝ち÷(勝ち＋負け)。引分・中断・結果の記載がない棋譜は除外",14,y+summaryH-9,7.5f,INK2,Paint.Align.LEFT,false);
 }
 private void chip(Canvas c,float x,float y,String label,String value,String note){
  paint.reset();paint.setAntiAlias(true);paint.setColor(0xff33241f);c.drawRoundRect(new RectF(x,y,x+60,y+42),6,6,paint);
  text(c,label,x+6,y+12,7.5f,INK2,Paint.Align.LEFT,false);
  text(c,fit(value,12,50,true),x+6,y+28,12,Color.WHITE,Paint.Align.LEFT,true);
  if(!note.isEmpty())text(c,fit(note,7.5f,50,false),x+6,y+38.5f,7.5f,INK2,Paint.Align.LEFT,false);
 }
 private void drawInsights(Canvas c,float y){
  card(c,y,insightsH,"ひとことで");text(c,"棋譜から自動でまとめています",386,y+20,7.5f,INK2,Paint.Align.RIGHT,false);
  for(int i=0;i<insightLines.size();i++)text(c,insightLines.get(i),14,y+38+i*INSIGHT_LINE,9.5f,INK,Paint.Align.LEFT,false);
 }

 // ---- recent form

 private void drawForm(Canvas c,float y){
  KifuStats s=stats;KifuStats.Tally t=new KifuStats.Tally();for(KifuStats.Mine m:s.recent)t.add(m.result);
  card(c,y,FORM_H,"直近"+s.recent.size()+"局の勝ち負け");
  text(c,t.wins+"勝"+t.losses+"敗"+(t.draws+t.other>0?"・他"+(t.draws+t.other):""),386,y+20,9,INK,Paint.Align.RIGHT,true);
  float w=formWidth(),top=y+FORM_TOP;
  for(int i=0;i<KifuStats.RECENT;i++){
   float x=formX(i);RectF r=new RectF(x,top,x+w,top+FORM_CELL);paint.reset();paint.setAntiAlias(true);
   if(i>=s.recent.size()){paint.setStyle(Paint.Style.STROKE);paint.setStrokeWidth(.6f);paint.setColor(TRACK);c.drawRoundRect(r,3,3,paint);continue;}
   int result=s.recent.get(i).result;paint.setColor(result==KifuStats.WIN?WIN:result==KifuStats.LOSS?LOSS:NEUTRAL);c.drawRoundRect(r,3,3,paint);
   text(c,result==KifuStats.WIN?"勝":result==KifuStats.LOSS?"負":result==KifuStats.DRAW?"分":"他",x+w/2,top+14,9.5f,Color.WHITE,Paint.Align.CENTER,true);
  }
  text(c,"← 古い",14,top+FORM_CELL+12,7.5f,INK2,Paint.Align.LEFT,false);
  text(c,"マスをタップでその対局",200,top+FORM_CELL+12,7.5f,INK2,Paint.Align.CENTER,false);
  text(c,"新しい →",386,top+FORM_CELL+12,7.5f,INK2,Paint.Align.RIGHT,false);
 }
 private void drawBalance(Canvas c,float y){
  int[] b=stats.balance;int n=b.length,now=n==0?0:b[n-1];
  card(c,y,BALANCE_H,"勝ち越し数の推移");
  text(c,n==0?"":"いま "+KifuStats.signed(now)+(now>0?"（勝ち越し）":now<0?"（負け越し）":"（五分）"),386,y+20,9,INK,Paint.Align.RIGHT,true);
  subtitle(c,y,"勝ちで＋1、負けで−1。0の線より上は勝ち越し、下は負け越し");
  RectF chart=new RectF(36,y+48,380,y+140);
  if(n<2){text(c,"勝ち・負けが2局以上になると表示します",chart.centerX(),chart.centerY()+3,9,INK2,Paint.Align.CENTER,false);return;}
  int hi=0,lo=0;for(int v:b){hi=Math.max(hi,v);lo=Math.min(lo,v);}if(hi==lo)hi=lo+1;
  float[] xs=new float[n+1],ys=new float[n+1];
  for(int i=0;i<=n;i++){int v=i==0?0:b[i-1];xs[i]=chart.left+chart.width()*i/n;ys[i]=chart.top+chart.height()*(hi-v)/(float)(hi-lo);}
  float zero=chart.top+chart.height()*hi/(float)(hi-lo);
  for(int v:new int[]{hi,lo}){if(v==0)continue;float py=chart.top+chart.height()*(hi-v)/(float)(hi-lo);paint.reset();paint.setColor(GRID);paint.setStrokeWidth(.5f);c.drawLine(chart.left,py,chart.right,py,paint);text(c,KifuStats.signed(v),chart.left-3,py+3,7,INK2,Paint.Align.RIGHT,false);}
  Path area=new Path();area.moveTo(xs[0],zero);for(int i=0;i<=n;i++)area.lineTo(xs[i],ys[i]);area.lineTo(xs[n],zero);area.close();
  paint.reset();paint.setAntiAlias(true);
  c.save();c.clipRect(chart.left,chart.top-2,chart.right,zero);paint.setColor((WIN&0x00ffffff)|0x66000000);c.drawPath(area,paint);c.restore();
  c.save();c.clipRect(chart.left,zero,chart.right,chart.bottom+2);paint.setColor((LOSS&0x00ffffff)|0x66000000);c.drawPath(area,paint);c.restore();
  paint.reset();paint.setColor(BASE);paint.setStrokeWidth(.9f);c.drawLine(chart.left,zero,chart.right,zero,paint);text(c,"0",chart.left-3,zero+3,7,INK2,Paint.Align.RIGHT,false);
  Path line=new Path();line.moveTo(xs[0],ys[0]);for(int i=1;i<=n;i++)line.lineTo(xs[i],ys[i]);
  paint.reset();paint.setAntiAlias(true);paint.setStyle(Paint.Style.STROKE);paint.setStrokeJoin(Paint.Join.ROUND);paint.setStrokeCap(Paint.Cap.ROUND);paint.setStrokeWidth(1.6f);paint.setColor(INK);c.drawPath(line,paint);
  int dot=now>0?WIN:now<0?LOSS:NEUTRAL;paint.reset();paint.setAntiAlias(true);paint.setColor(CARD);c.drawCircle(xs[n],ys[n],3.8f,paint);paint.setColor(dot);c.drawCircle(xs[n],ys[n],2.8f,paint);
  // The final value beside its dot, on the side the line does not come from.
  boolean below=ys[n-1]<ys[n]?ys[n]+14<chart.bottom+8:ys[n]<chart.top+12;
  text(c,KifuStats.signed(now),xs[n]-6,below?ys[n]+13:ys[n]-6,8.5f,INK,Paint.Align.RIGHT,true);
  text(c,"開始"+(stats.firstDate.isEmpty()?"":" "+dateOnly(stats.firstDate)),chart.left,chart.bottom+12,7.5f,INK2,Paint.Align.LEFT,false);
  text(c,n+"局目"+(stats.lastDate.isEmpty()?"":" "+dateOnly(stats.lastDate)),chart.right,chart.bottom+12,7.5f,INK2,Paint.Align.RIGHT,false);
  text(c,"引分・中断・結果なしは数えません",chart.left,chart.bottom+26,7.5f,INK2,Paint.Align.LEFT,false);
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
  text(c,KifuStats.whole(stats.rolling[n-1]),Math.min(lastX,392),lastY<chart.top+12?lastY+12:lastY-6,8,INK,Paint.Align.RIGHT,true);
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
 private void drawMonths(Canvas c,float y){
  card(c,y,MONTH_H,"月別の成績");legend(c,y+20,true);
  subtitle(c,y,"棒の高さ＝対局数、上の数字＝その月の勝率"+(stats.undated>0?"（日時のない棋譜"+stats.undated+"局は除く）":""));
  RectF chart=new RectF(30,y+56,386,y+140);
  ArrayList<String> keys=new ArrayList<>(stats.months.keySet());int max=1;for(KifuStats.Tally t:stats.months.values())max=Math.max(max,t.games());
  int top=niceMax(max);gridY(c,chart,top);
  float group=chart.width()/keys.size(),bw=Math.min(22,group*.56f);String year="";
  for(int i=0;i<keys.size();i++){
   KifuStats.Tally t=stats.months.get(keys.get(i));float cx=chart.left+group*(i+.5f);
   float columnTop=stack(c,cx-bw/2,cx+bw/2,chart,top,t);
   text(c,KifuStats.whole(t.rate()),cx,columnTop-3,7.5f,INK,Paint.Align.CENTER,true);
   String k=keys.get(i);text(c,Integer.parseInt(k.substring(5))+"月",cx,chart.bottom+11,7.5f,INK2,Paint.Align.CENTER,false);
   if(!k.substring(0,4).equals(year)){year=k.substring(0,4);text(c,year+"年",cx,chart.bottom+21,7,INK2,Paint.Align.CENTER,false);}
  }
 }
 /** Stacked column of wins (bottom), losses and the rest; returns the column's top. */
 private float stack(Canvas c,float x0,float x1,RectF chart,int top,KifuStats.Tally t){
  int[] parts={t.wins,t.losses,t.draws+t.other},colors={WIN,LOSS,NEUTRAL};int last=-1;for(int i=0;i<3;i++)if(parts[i]>0)last=i;
  float base=chart.bottom,unit=chart.height()/top;
  for(int i=0;i<3;i++){
   if(parts[i]==0)continue;float h=unit*parts[i],y0=base-h;paint.reset();paint.setAntiAlias(true);paint.setColor(colors[i]);
   if(i==last){c.drawRoundRect(new RectF(x0,y0,x1,base),2,2,paint);c.drawRect(x0,Math.max(y0,base-2),x1,base,paint);}
   else c.drawRect(x0,y0+Math.min(1,h/3),x1,base,paint);
   base=y0;
  }
  return base;
 }

 // ---- how games are won and lost

 private void drawSides(Canvas c,float y){
  KifuStats s=stats;card(c,y,SIDES_H,"先手・後手別の勝率");legend(c,y+20,false);
  String note;double ds=s.sente.rate(),dg=s.gote.rate();
  if(s.sente.decided()<3||s.gote.decided()<3)note="どちらかの勝ち負けが3局未満のため比較しません";
  else{double d=KifuStats.points(ds-dg);note=Math.abs(d)<5?"先手と後手の差は小さめです（5ポイント未満）":(d>0?"先手":"後手")+"のほうが"+KifuStats.one(Math.abs(d))+"ポイント高い";}
  subtitle(c,y,note);
  side(c,110,y+88,"▲ 先手",s.sente);side(c,290,y+88,"△ 後手",s.gote);
 }
 private void side(Canvas c,float cx,float cy,String label,KifuStats.Tally t){
  text(c,label,cx-38,cy-2,11,Color.WHITE,Paint.Align.RIGHT,true);
  donut(c,cx,cy-6,30,9,t);
  text(c,KifuStats.percent(t.rate()),cx,cy-2,11.5f,Color.WHITE,Paint.Align.CENTER,true);
  text(c,t.games()==0?"対局なし":t.wins+"勝"+t.losses+"敗"+(t.draws+t.other>0?"・他"+(t.draws+t.other):""),cx,cy+40,9,INK,Paint.Align.CENTER,false);
 }
 private void drawMoves(Canvas c,float y){
  KifuStats s=stats;card(c,y,movesH,"何手で負けたか・勝ったか（総手数）");legend(c,y+20,false);
  int most=0;for(int i=1;i<s.lossBuckets.length;i++)if(s.lossBuckets[i]>s.lossBuckets[most])most=i;
  subtitle(c,y,s.all.losses==0?"負けた対局はありません":"負けは"+KifuStats.BUCKET_WORDS[most]+"が最多（"+s.lossBuckets[most]+"局）。右端は手数ごとの勝率");
  float top=y+50,center=200,half=128;int max=1;for(int i=0;i<KifuStats.BUCKETS.length;i++)max=Math.max(max,Math.max(s.winBuckets[i],s.lossBuckets[i]));
  text(c,"← 負け",center-26,top-3,8,INK,Paint.Align.RIGHT,true);text(c,"手数",center,top-3,7.5f,INK2,Paint.Align.CENTER,false);text(c,"勝ち →",center+26,top-3,8,INK,Paint.Align.LEFT,true);text(c,"勝率",374,top-3,7.5f,INK2,Paint.Align.CENTER,false);
  float unit=(half-22)/max;
  for(int i=0;i<KifuStats.BUCKETS.length;i++){
   float row=top+3+i*MOVE_ROW,b0=row+3,b1=row+13;int lo=s.lossBuckets[i],wi=s.winBuckets[i];
   if(i%2==0){paint.reset();paint.setColor(0xff2c1e1a);c.drawRect(14,row,386,row+MOVE_ROW,paint);}
   text(c,KifuStats.BUCKETS[i],center,row+11.5f,8,INK,Paint.Align.CENTER,false);
   if(lo>0){float x=center-24-unit*lo;bar(c,x,b0,center-24,b1,LOSS);text(c,""+lo,x-3,row+11.5f,8,INK,Paint.Align.RIGHT,true);}
   if(wi>0){float x=center+24+unit*wi;bar(c,center+24,b0,x,b1,WIN);text(c,""+wi,x+3,row+11.5f,8,INK,Paint.Align.LEFT,true);}
   text(c,lo+wi==0?"":KifuStats.whole(wi/(double)(lo+wi)),374,row+11.5f,8,lo+wi==0?INK2:INK,Paint.Align.CENTER,false);
  }
  KifuStats.MoveSummary l=s.lossMoves,w=s.winMoves;float by=top+3+KifuStats.BUCKETS.length*MOVE_ROW;
  text(c,"負け "+l.count+"局："+(l.count==0?"―":"平均"+one(l.average)+"手・中央値"+one(l.median)+"手・最短"+l.min+"手"),14,by+16,9,Color.WHITE,Paint.Align.LEFT,false);
  text(c,"勝ち "+w.count+"局："+(w.count==0?"―":"平均"+one(w.average)+"手・中央値"+one(w.median)+"手・最長"+w.max+"手"),14,by+31,9,Color.WHITE,Paint.Align.LEFT,false);
 }
 private void drawReasons(Canvas c,float y){
  card(c,y,44+reasonRows*20,"終局の内訳");
  text(c,"負けた理由",14,y+37,9.5f,INK,Paint.Align.LEFT,true);swatch(c,72,y+30,LOSS);
  text(c,"勝った理由",206,y+37,9.5f,INK,Paint.Align.LEFT,true);swatch(c,264,y+30,WIN);
  reasons(c,14,y+44,stats.lossReasons,stats.all.losses,LOSS);reasons(c,206,y+44,stats.winReasons,stats.all.wins,WIN);
 }
 private void reasons(Canvas c,float x,float y,LinkedHashMap<String,Integer> counts,int total,int color){
  if(counts.isEmpty()){text(c,"なし",x,y+12,9,INK2,Paint.Align.LEFT,false);return;}
  ArrayList<Map.Entry<String,Integer>> rows=new ArrayList<>(counts.entrySet());
  int max=rows.get(0).getValue(),shown=Math.min(MAX_REASONS,rows.size()),rest=0;
  for(int i=MAX_REASONS-1;i<rows.size()&&rows.size()>MAX_REASONS;i++)rest+=rows.get(i).getValue();
  for(int i=0;i<shown;i++){
   boolean folded=rows.size()>MAX_REASONS&&i==MAX_REASONS-1;String label=folded?"その他":rows.get(i).getKey();int n=folded?rest:rows.get(i).getValue();
   float row=y+i*20;text(c,fit(label,9.5f,52,false),x,row+11,9.5f,Color.WHITE,Paint.Align.LEFT,false);
   float b0=x+56,b1=x+128;bar(c,b0,row+3,b0+Math.max(2,(b1-b0)*n/(float)Math.max(max,1)),row+11,color);
   text(c,n+"局 "+KifuStats.share(n,total)+"%",x+178,row+11,8.5f,INK,Paint.Align.RIGHT,false);
  }
 }

 // ---- opponents, timing and openings

 private void drawStrength(Canvas c,float y){
  KifuStats s=stats;card(c,y,52+3*RATE_ROW+6,"相手の強さ別");legend(c,y+20,false);
  subtitle(c,y,"段級・レートが両者に書かれた"+s.compared+"局（レート差"+KifuStats.RATING_EQUAL+"未満は同格）");
  for(int k=0;k<3;k++)rateRow(c,y+46+k*RATE_ROW,KifuStats.STRENGTH[k],s.strength[k],56);
 }
 private void drawTimes(Canvas c,float y){
  KifuStats s=stats;card(c,y,TIME_H,"時間帯・曜日別");legend(c,y+20,true);
  subtitle(c,y,"棒の高さ＝対局数、上の数字＝勝率（開始日時の記載がある棋譜）");
  int max=1;for(KifuStats.Tally t:s.timeBands)max=Math.max(max,t.games());for(KifuStats.Tally t:s.weekdays)max=Math.max(max,t.games());int top=niceMax(max);
  RectF left=new RectF(30,y+60,150,y+132),right=new RectF(182,y+60,386,y+132);
  gridY(c,left,top);gridY(c,right,top);
  float g=left.width()/4,bw=Math.min(20,g*.56f);
  for(int k=0;k<4;k++){
   float cx=left.left+g*(k+.5f);KifuStats.Tally t=s.timeBands[k];float topY=stack(c,cx-bw/2,cx+bw/2,left,top,t);
   if(t.games()>0)text(c,KifuStats.whole(t.rate()),cx,topY-3,7.5f,INK,Paint.Align.CENTER,true);
   text(c,KifuStats.TIME_BANDS[k],cx,left.bottom+11,8,INK,Paint.Align.CENTER,false);text(c,KifuStats.TIME_HOURS[k],cx,left.bottom+21,6.5f,INK2,Paint.Align.CENTER,false);
  }
  g=right.width()/7;bw=Math.min(18,g*.56f);
  for(int k=0;k<7;k++){
   float cx=right.left+g*(k+.5f);KifuStats.Tally t=s.weekdays[k];float topY=stack(c,cx-bw/2,cx+bw/2,right,top,t);
   if(t.games()>0)text(c,KifuStats.whole(t.rate()),cx,topY-3,7.5f,INK,Paint.Align.CENTER,true);
   text(c,KifuStats.WEEKDAYS[k],cx,right.bottom+11,8,INK,Paint.Align.CENTER,false);
  }
  if(s.untimed>0)text(c,"時刻のない棋譜"+s.untimed+"局は時間帯に含みません",386,y+TIME_H-6,7,INK2,Paint.Align.RIGHT,false);
 }
 private void drawOpenings(Canvas c,float y){
  KifuStats s=stats;card(c,y,openingsH,"戦型別（棋譜に記載の戦型）");legend(c,y+20,false);
  int written=0;for(KifuStats.Tally t:s.openings.values())written+=t.games();
  subtitle(c,y,"戦型が書かれた棋譜"+written+"局（将棋ウォーズなど）。多い順");
  for(int i=0;i<openingNames.size();i++){String name=openingNames.get(i);KifuStats.Tally t=s.openings.get(name);rateRow(c,y+46+i*RATE_ROW,name+" "+t.games()+"局",t,96);}
  if(s.openings.size()>MAX_OPENINGS)text(c,"ほか"+(s.openings.size()-MAX_OPENINGS)+"種類",14,y+openingsH-8,8,INK2,Paint.Align.LEFT,false);
 }
 private void drawGroups(Canvas c,float y){
  float h=40+groupNames.size()*GROUP_ROW+(stats.groups.size()>MAX_GROUPS?14:0);
  card(c,y,h,"棋戦別");text(c,"タップで絞り込み",56,y+20,7.5f,INK2,Paint.Align.LEFT,false);legend(c,y+20,false);
  for(int i=0;i<groupNames.size();i++){KifuStats.Tally t=stats.groups.get(groupNames.get(i));rateRow(c,y+38+i*GROUP_ROW,groupNames.get(i),t,140);}
  if(stats.groups.size()>MAX_GROUPS)text(c,"ほか"+(stats.groups.size()-MAX_GROUPS)+"件は「絞り込み」から選べます",14,y+h-6,8,INK2,Paint.Align.LEFT,false);
 }
 /** Label, a 100% bar of wins and losses with a 50% tick, the win rate and the record. */
 private void rateRow(Canvas c,float row,String label,KifuStats.Tally t,float labelWidth){
  text(c,fit(label,9.5f,labelWidth,false),14,row+11,9.5f,Color.WHITE,Paint.Align.LEFT,false);
  float x0=14+labelWidth+8,x1=270,b0=row+3,b1=row+12;int d=t.decided();
  if(d==0)bar(c,x0,b0,x1,b1,TRACK);
  else{
   float gap=t.wins>0&&t.losses>0?1.5f:0,w=(x1-x0-gap)*t.wins/d;
   if(t.wins>0)bar(c,x0,b0,x0+w,b1,WIN);if(t.losses>0)bar(c,x0+w+gap,b0,x1,b1,LOSS);
  }
  paint.reset();paint.setColor(0xffe9e2d6);paint.setStrokeWidth(.8f);float mid=(x0+x1)/2;c.drawLine(mid,b0-2,mid,b1+2,paint);
  text(c,KifuStats.whole(t.rate()),276,row+11.5f,9.5f,Color.WHITE,Paint.Align.LEFT,true);
  text(c,t.wins+"勝"+t.losses+"敗"+(t.draws+t.other>0?"他"+(t.draws+t.other):""),386,row+11,8.5f,INK2,Paint.Align.RIGHT,false);
 }

 // ---- list

 private void drawList(Canvas c,float y,float clipTop,float clipBottom){
  List<KifuStats.Entry> listed=stats.listed;float h=38+Math.max(1,listed.size())*ROW+12;card(c,y,h,"コピーした棋譜（新しい順）");
  text(c,"タップで詳細・検討",386,y+20,7.5f,INK2,Paint.Align.RIGHT,false);
  if(listed.isEmpty()){text(c,"この条件の棋譜はありません",200,listTop+18,9.5f,INK2,Paint.Align.CENTER,false);return;}
  int first=Math.max(0,(int)((clipTop-listTop)/ROW)-1),last=Math.min(listed.size()-1,(int)((clipBottom-listTop)/ROW)+1);
  for(int i=first;i<=last;i++){
   KifuParser.Game g=listed.get(i).game;int side=listedSide[i];float row=listTop+i*ROW;
   paint.reset();paint.setColor(0xff4a3a32);paint.setStrokeWidth(.5f);c.drawLine(14,row,386,row,paint);
   String badge;int color;
   if(side==KifuParser.BLACK||side==KifuParser.WHITE){int result=new KifuStats.Mine(listed.get(i),side).result;badge=result==KifuStats.WIN?"勝":result==KifuStats.LOSS?"負":result==KifuStats.DRAW?"分":"他";color=result==KifuStats.WIN?WIN:result==KifuStats.LOSS?LOSS:NEUTRAL;}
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

 /** Ring of wins and losses (the two parts of the win rate) with a small surface gap; a track when there are none. */
 private void donut(Canvas c,float cx,float cy,float r,float stroke,KifuStats.Tally t){
  RectF box=new RectF(cx-r,cy-r,cx+r,cy+r);paint.reset();paint.setAntiAlias(true);paint.setStyle(Paint.Style.STROKE);paint.setStrokeWidth(stroke);
  int d=t.decided();if(d==0){paint.setColor(TRACK);c.drawCircle(cx,cy,r,paint);return;}
  float gap=t.wins>0&&t.losses>0?3:0,usable=360-2*gap,win=usable*t.wins/d;
  if(t.wins>0){paint.setColor(WIN);c.drawArc(box,-90+gap/2,win,false,paint);}
  if(t.losses>0){paint.setColor(LOSS);c.drawArc(box,-90+gap/2+win+gap,usable-win,false,paint);}
 }
 private void gridY(Canvas c,RectF chart,int top){
  for(int i=0;i<=4;i++){
   float py=chart.bottom-chart.height()*i/4;paint.reset();paint.setColor(i==0?BASE:GRID);paint.setStrokeWidth(i==0?.8f:.5f);c.drawLine(chart.left,py,chart.right,py,paint);
   if(i%2==0&&top*i%4==0)text(c,String.valueOf(top*i/4),chart.left-3,py+3,7,INK2,Paint.Align.RIGHT,false);
  }
 }
 /** 勝ち・負け (and 引分・他) legend ending at the right edge of a card's title row. */
 private void legend(Canvas c,float baseline,boolean rest){
  float x=rest?262:318;
  swatch(c,x,baseline-7,WIN);text(c,"勝ち",x+10,baseline,8.5f,INK,Paint.Align.LEFT,false);
  swatch(c,x+38,baseline-7,LOSS);text(c,"負け",x+48,baseline,8.5f,INK,Paint.Align.LEFT,false);
  if(rest){swatch(c,x+76,baseline-7,NEUTRAL);text(c,"引分・他",x+86,baseline,8.5f,INK,Paint.Align.LEFT,false);}
 }
 private void swatch(Canvas c,float x,float y,int color){paint.reset();paint.setAntiAlias(true);paint.setColor(color);c.drawRoundRect(new RectF(x,y,x+7,y+7),1.2f,1.2f,paint);}
 private void bar(Canvas c,float x0,float y0,float x1,float y1,int color){if(x1<=x0)return;paint.reset();paint.setAntiAlias(true);paint.setColor(color);float r=Math.min(2,(x1-x0)/2);c.drawRoundRect(new RectF(x0,y0,x1,y1),r,r,paint);}
 static int niceMax(int max){int[] steps={1,2,4,8,12,16,20,40,60,80,100,200,400,600,800,1000};for(int s:steps)if(s>=max)return s;return ((max+399)/400)*400;}
 private static String one(double x){return Math.abs(x-Math.rint(x))<1e-9?String.valueOf((long)Math.rint(x)):String.format(Locale.US,"%.1f",x);}
 private static String dateOnly(String s){int i=s.indexOf(' ');return i<0?s:s.substring(0,i);}
 private void text(Canvas c,String s,float x,float y,float size,int color,Paint.Align align,boolean bold){
  paint.reset();paint.setAntiAlias(true);paint.setTextSize(size);paint.setColor(color);paint.setTypeface(bold?Fonts.bold:Fonts.medium);
  paint.setTextAlign(align);c.drawText(s,x,y,paint);
 }
 private float textWidth(String s,float size,boolean bold){paint.reset();paint.setTextSize(size);paint.setTypeface(bold?Fonts.bold:Fonts.medium);return paint.measureText(s);}
 private String fit(String s,float size,float width,boolean bold){
  paint.reset();paint.setTextSize(size);paint.setTypeface(bold?Fonts.bold:Fonts.medium);
  if(paint.measureText(s)<=width)return s;
  int n=s.length();while(n>1&&paint.measureText(s.substring(0,n)+"…")>width)n--;return s.substring(0,n)+"…";
 }
 private static boolean wordChar(char ch){return ch<128&&(Character.isLetterOrDigit(ch)||ch=='.'||ch=='%'||ch=='_'||ch=='-');}
 /** Lines of at most width units: Japanese breaks anywhere, but numbers and words stay whole and 、。） never start a line. */
 List<String> wrap(String s,float size,float width,boolean bold){
  paint.reset();paint.setTextSize(size);paint.setTypeface(bold?Fonts.bold:Fonts.medium);
  ArrayList<String> out=new ArrayList<>();int start=0;
  while(start<s.length()){
   int end=start+1;while(end<s.length()&&paint.measureText(s,start,end+1)<=width)end++;
   if(end<s.length()){int k=end;while(k>start+1&&wordChar(s.charAt(k-1))&&wordChar(s.charAt(k)))k--;if(k>start+1)end=k;}
   while(end<s.length()&&"、。）」%".indexOf(s.charAt(end))>=0)end++;
   out.add(s.substring(start,end));start=end;
  }
  return out;
 }
}
