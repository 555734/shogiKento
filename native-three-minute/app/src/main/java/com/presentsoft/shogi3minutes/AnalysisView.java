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
 * strength, time of day and weekday), 戦型 judged from the moves (formation, the user's and the
 * opponent's strategy, 相居飛車 kinds, the 戦型 written in the records), per event, and the list of copied
 * records. Text is at least 12 units (body 14, titles 16.5). Rows of strategies, formations and events
 * narrow the page when tapped. Sits in a ScrollView of RecordAnalysisActivity. iOS draws the same cards in
 * RecordAnalysisView.swift.
 */
final class AnalysisView extends View {
 interface Listener {void accounts();void filter(String filter);void game(KifuStats.Entry entry,int side);}
 static final int WIN=0xff338ced,LOSS=0xffe76624,NEUTRAL=0xff8f8a84,TRACK=0xff4a3c36,CARD=0xff241815,GRID=0xff47362f,BASE=0xffa99c90;
 static final int INK=0xfff6f1ea,INK2=0xffcac4bb,HEAD=0xffffe3ae,CHIP=0xff33241f,STRIPE=0xff2c1e1a;
 /** Text sizes in the 400-unit space: the smallest text is 12 units. */
 static final float XS=12,SM=12.5f,BODY=14,LABEL=14.5f,TITLE=16.5f,SECTION=18.5f;
 static final float L=4,R=396,X0=16,X1=384,W=X1-X0;
 static final float GAP=10,HEADER=40,RATE_ROW=44,ROW=60,MOVE_ROW=26,REASON_ROW=28,LINE=22,SUB_LINE=18,FORM_TOP=44,FORM_CELL=28,EMPTY_H=220;
 static final int MAX_GROUPS=12,MAX_REASONS=6,MAX_OPENINGS=8;
 static final int NO_LEGEND=0,WIN_LOSS=2,WITH_REST=3;

 /** Rows of a win-rate card: label, tally and the filter a tap applies (null: not tappable). */
 static final class Rows {
  final ArrayList<String> labels=new ArrayList<>(),filters=new ArrayList<>();final ArrayList<KifuStats.Tally> tallies=new ArrayList<>();
  float y,h,top;int more;
  void clear(){labels.clear();filters.clear();tallies.clear();more=0;}
  void add(String label,KifuStats.Tally t,String filter){labels.add(label);tallies.add(t);filters.add(filter);}
  int size(){return labels.size();}
 }

 final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
 final Listener listener;
 KifuStats stats;List<String> accounts=Collections.emptyList();boolean loaded;String message="";int withoutText;
 float scale=1,contentHeight=EMPTY_H+16;
 float ySummary,hSummary,yInsights,hInsights,yForm,yBalance,hBalance,yTrend,hTrend,yMonths,hMonths,ySides,hSides,yMoves,hMoves,yReasons,hReasons,yTime,hTime,yGroups,yList,listTop;
 float yStrength,yForms,yMyStyles,yOpponentStyles,yKinds,yOpenings,yStyleNote,hStyleNote;
 final Rows strengthRows=new Rows(),formRows=new Rows(),myRows=new Rows(),opponentRows=new Rows(),kindRows=new Rows(),openingRows=new Rows(),groupRows=new Rows();
 final ArrayList<String> insightLines=new ArrayList<>();
 final ArrayList<float[]> headerY=new ArrayList<>();final ArrayList<String> headerText=new ArrayList<>();
 /** Event names of the per-event rows, largest first (for tests). */
 final ArrayList<String> groupNames=new ArrayList<>();
 /** Tappable rows: top, bottom and the filter. */
 final ArrayList<float[]> tapRows=new ArrayList<>();final ArrayList<String> tapFilters=new ArrayList<>();
 int reasonRowsLoss,reasonRowsWin;
 int[] listedSide=new int[0];
 private final HashMap<String,List<String>> wrapped=new HashMap<>();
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
  return (stats.filter.isEmpty()?"":"絞り込み："+KifuStats.filterLabel(stats.filter)+"。")+"自分の対局"+stats.mine.size()+"局、"+stats.all.wins+"勝"+stats.all.losses+"敗、勝率"+KifuStats.percent(stats.all.rate())+"。"+String.join("",stats.insights());
 }

 // ------------------------------------------------------------------ layout and touch

 private float header(float y,String text){headerY.add(new float[]{y});headerText.add(text);return y+HEADER;}
 boolean hasTimes(){for(KifuStats.Tally t:stats.weekdays)if(t.games()>0)return true;return false;}
 void layout(){
  float y=8;headerY.clear();headerText.clear();tapRows.clear();tapFilters.clear();wrapped.clear();
  if(stats==null||stats.records==0){contentHeight=y+EMPTY_H+8;return;}
  KifuStats s=stats;boolean mine=!s.mine.isEmpty();
  ySummary=y;hSummary=summaryHeight();y+=hSummary+GAP;
  if(mine){
   insightLines.clear();List<String> insights=s.insights();
   if(insights.isEmpty())insightLines.add("・対局が増えると、ここに傾向をまとめます。");
   for(String line:insights){List<String> parts=lines("・"+line,BODY,W-4,false);for(int i=0;i<parts.size();i++)insightLines.add(i==0?parts.get(i):"　"+parts.get(i));}
   hInsights=48+insightLines.size()*LINE;yInsights=y;y+=hInsights+GAP;
   y=header(y,"最近の調子");
   yForm=y;y+=FORM_TOP+FORM_CELL+30+GAP;
   yBalance=y;hBalance=HEADER+subH(balanceNote())+8+116+48;y+=hBalance+GAP;
   yTrend=y;hTrend=72+116+48;y+=hTrend+GAP;
   if(!s.months.isEmpty()){yMonths=y;hMonths=headH("月別の成績",WITH_REST)+subH(monthsNote())+22+96+42;y+=hMonths+GAP;}
   y=header(y,"勝ち方・負け方");
   ySides=y;hSides=headH("先手・後手別の勝率",WIN_LOSS)+subH(sidesNote())+152;y+=hSides+GAP;
   yMoves=y;hMoves=headH(MOVES_TITLE,WIN_LOSS)+subH(movesNote())+22+KifuStats.BUCKETS.length*MOVE_ROW+moveSummaryH()+6;y+=hMoves+GAP;
   reasonRowsLoss=Math.max(1,Math.min(MAX_REASONS,s.lossReasons.size()));reasonRowsWin=Math.max(1,Math.min(MAX_REASONS,s.winReasons.size()));
   yReasons=y;hReasons=HEADER+2*30+(reasonRowsLoss+reasonRowsWin)*REASON_ROW+12;y+=hReasons+GAP;
   if(s.compared>0||hasTimes()){
    y=header(y,"相手の強さ・時間帯");
    if(s.compared>0){
     strengthRows.clear();for(int k=0;k<3;k++)strengthRows.add(KifuStats.STRENGTH[k]+" "+s.strength[k].games()+"局",s.strength[k],null);
     yStrength=y;y=rateCard(strengthRows,y,"相手の強さ別",strengthNote(),null)+GAP;
    }
    if(hasTimes()){yTime=y;hTime=headH("時間帯・曜日別",WITH_REST)+subH(timesNote())+292+(s.untimed>0?48:28);y+=hTime+GAP;}
   }
   y=header(y,"戦型（指し手から判定）");
   if(s.styled==0){yStyleNote=y;hStyleNote=HEADER+subH(styleNote())+4;y+=hStyleNote+GAP;}
   else{
    fill(formRows,KifuStats.FORMS,s.forms,"form:");yForms=y;y=rateCard(formRows,y,"対局の形",styleNote(),null)+GAP;
    fill(myRows,KifuOpening.STYLES,s.myStyles,"style:");yMyStyles=y;y=rateCard(myRows,y,"自分の戦法",MY_NOTE,null)+GAP;
    fill(opponentRows,KifuOpening.STYLES,s.opponentStyles,"versus:");yOpponentStyles=y;y=rateCard(opponentRows,y,"相手の戦法",OPPONENT_NOTE,null)+GAP;
    if(s.forms[KifuStats.AI_IBISHA].games()>0){fill(kindRows,KifuOpening.KINDS,s.kinds,"kind:");yKinds=y;y=rateCard(kindRows,y,"相居飛車の内訳",KINDS_NOTE,null)+GAP;}
   }
   if(!s.openings.isEmpty()){
    openingRows.clear();
    for(Map.Entry<String,KifuStats.Tally> e:s.openings.entrySet())if(openingRows.size()<MAX_OPENINGS)openingRows.add(e.getKey()+" "+e.getValue().games()+"局",e.getValue(),null);
    openingRows.more=s.openings.size()-openingRows.size();
    yOpenings=y;y=rateCard(openingRows,y,"棋譜に記載の戦型",openingsNote(),openingsFooter())+GAP;
   }
   y=header(y,"棋戦別・棋譜一覧");
   groupRows.clear();groupNames.clear();
   for(Map.Entry<String,KifuStats.Tally> e:s.groups.entrySet()){if(groupRows.size()==MAX_GROUPS)break;groupRows.add(e.getKey(),e.getValue(),"event:"+e.getKey());groupNames.add(e.getKey());}
   groupRows.more=s.groups.size()-groupRows.size();
   yGroups=y;y=rateCard(groupRows,y,"棋戦別",GROUPS_NOTE,groupsFooter())+GAP;
  }
  yList=y;listTop=y+46;y=listTop+Math.max(1,s.listed.size())*ROW+10;
  contentHeight=y+8;
 }
 private void fill(Rows rows,String[] names,KifuStats.Tally[] t,String prefix){
  rows.clear();for(int k=0;k<names.length;k++)if(t[k].games()>0)rows.add(names[k]+" "+t[k].games()+"局",t[k],prefix+names[k]);
 }
 /** Lays out a card of win-rate rows at y; returns its bottom. */
 private float rateCard(Rows rows,float y,String title,String note,String footer){
  rows.y=y;rows.top=y+headH(title,WIN_LOSS)+subH(note);
  for(int i=0;i<rows.size();i++)if(rows.filters.get(i)!=null){tapRows.add(new float[]{rows.top+i*RATE_ROW,rows.top+(i+1)*RATE_ROW});tapFilters.add(rows.filters.get(i));}
  rows.h=rows.top-y+rows.size()*RATE_ROW+(footer!=null?24:0)+6;
  return y+rows.h;
 }
 @Override protected void onMeasure(int w,int h){int width=MeasureSpec.getSize(w);scale=width/400f;setMeasuredDimension(width,Math.round(contentHeight*scale));}
 @Override public boolean onTouchEvent(MotionEvent e){return taps.onTouchEvent(e)||super.onTouchEvent(e);}
 /** x and y in the 400-unit space. */
 void tap(float x,float y){
  if(stats==null||stats.records==0)return;
  if(y>=ySummary&&y<=ySummary+hSummary){if(stats.mine.isEmpty())listener.accounts();return;}
  if(!stats.mine.isEmpty()){
   if(y>=yForm+FORM_TOP-4&&y<=yForm+FORM_TOP+FORM_CELL+4){int i=formIndex(x);if(i>=0){KifuStats.Mine m=stats.recent.get(i);listener.game(m.entry,m.side);}return;}
   for(int i=0;i<tapRows.size();i++)if(y>=tapRows.get(i)[0]&&y<tapRows.get(i)[1]){listener.filter(tapFilters.get(i));return;}
  }
  if(y>=listTop&&!stats.listed.isEmpty()){int i=(int)((y-listTop)/ROW);if(i>=0&&i<stats.listed.size())listener.game(stats.listed.get(i),listedSide[i]);}
 }
 /** Content y of the middle of the row that applies a filter, or -1 (for tests). */
 float filterRowY(String filter){int i=tapFilters.indexOf(filter);return i<0?-1:(tapRows.get(i)[0]+tapRows.get(i)[1])/2;}
 /** Width of one square of the results strip and its left edge. */
 static float formWidth(){return (W-(KifuStats.RECENT-1)*2f)/KifuStats.RECENT;}
 static float formX(int i){return X0+i*(formWidth()+2);}
 int formIndex(float x){if(stats==null)return -1;for(int i=0;i<stats.recent.size();i++)if(x>=formX(i)-1&&x<=formX(i)+formWidth()+1)return i;return -1;}
 /** Content y of a list row, for tests. */
 float rowY(int index){return listTop+index*ROW+ROW/2;}
 /** Content x and y of a square of the results strip, for tests. */
 float[] formCenter(int index){return new float[]{formX(index)+formWidth()/2,yForm+FORM_TOP+FORM_CELL/2};}

 // ---- card heights and notes shared by layout and drawing

 static final String MOVES_TITLE="何手で負けたか・勝ったか";
 static final String MY_NOTE="自分が指した戦法ごとの勝率。タップで絞り込み",OPPONENT_NOTE="相手が指した戦法ごとの自分の勝率。タップで絞り込み",GROUPS_NOTE="行をタップすると、その棋戦だけで集計します";
 static final String KINDS_NOTE="最初の40手の形で分類。横歩取り＝飛車で3四（7六）の歩を取る、相掛かり＝角道を開けずに飛車先の歩を交換、角換わり＝角を交換、矢倉＝銀と金2枚の矢倉の形。タップで絞り込み";
 private float legendWidth(int kind){
  if(kind==NO_LEGEND)return 0;String[] t=kind==WITH_REST?new String[]{"勝ち","負け","引分・他"}:new String[]{"勝ち","負け"};
  float w=0;for(String s:t)w+=14+textWidth(s,SM,false)+10;return w-10;
 }
 /** Whether the legend sits on the title row (else on a row of its own). */
 private boolean legendInline(String title,int legend){return textWidth(title,TITLE,true)+14+legendWidth(legend)<=W;}
 private float headH(String title,int legend){return legend==NO_LEGEND||legendInline(title,legend)?HEADER:HEADER+24;}
 private float subH(String note){return note==null||note.isEmpty()?0:lines(note,SM,W,false).size()*SUB_LINE+6;}
 private String scopeText(){
  KifuStats s=stats;StringBuilder scope=new StringBuilder(KifuStats.filterLabel(s.filter)).append("・コピーした棋譜").append(s.records).append("局");
  if(!s.filter.isEmpty())scope.append("（対象").append(s.records-s.filteredOut).append("局）");
  return scope.append("・自分の対局").append(s.mine.size()).append("局").toString();
 }
 private String footText(){
  KifuStats s=stats;ArrayList<String> parts=new ArrayList<>();
  if(s.unmatched>0)parts.add("他人の棋譜 "+s.unmatched+"局");if(s.bothMatched>0)parts.add("先後とも自分 "+s.bothMatched+"局");if(s.duplicates>0)parts.add("重複 "+s.duplicates+"局");
  return (parts.isEmpty()?"":String.join("・",parts)+"は対象外。")+"勝率＝勝ち÷(勝ち＋負け)。引分・中断・結果の記載がない棋譜は除きます。";
 }
 private float summaryHeight(){
  float top=46+(lines(scopeText(),SM,W,false).size()-1)*18+12;
  if(stats.mine.isEmpty())return top+104;
  return top+112+60+12+lines(footText(),SM,W,false).size()*17+8;
 }
 private String balanceNote(){return "勝ちで＋1、負けで−1。0の線より上は勝ち越し、下は負け越し";}
 private String monthsNote(){return "棒の高さ＝対局数、上の数字＝その月の勝率"+(stats.undated>0?"（日時のない棋譜"+stats.undated+"局は除く）":"");}
 private String sidesNote(){
  KifuStats s=stats;if(s.sente.decided()<3||s.gote.decided()<3)return "どちらかの勝ち負けが3局未満のため比較しません";
  double d=KifuStats.points(s.sente.rate()-s.gote.rate());return Math.abs(d)<5?"先手と後手の差は小さめです（5ポイント未満）":(d>0?"先手":"後手")+"のほうが"+KifuStats.one(Math.abs(d))+"ポイント高い";
 }
 private int mostLoss(){int most=0;for(int i=1;i<stats.lossBuckets.length;i++)if(stats.lossBuckets[i]>stats.lossBuckets[most])most=i;return most;}
 private String movesNote(){return stats.all.losses==0?"負けた対局はありません":"負けは"+KifuStats.BUCKET_WORDS[mostLoss()]+"が最多（"+stats.lossBuckets[mostLoss()]+"局）。右端は手数ごとの勝率";}
 private String[] moveSummary(){
  KifuStats.MoveSummary l=stats.lossMoves,w=stats.winMoves;
  return new String[]{"負け "+l.count+"局："+(l.count==0?"―":"平均"+one(l.average)+"手・中央値"+one(l.median)+"手・最短"+l.min+"手"),
   "勝ち "+w.count+"局："+(w.count==0?"―":"平均"+one(w.average)+"手・中央値"+one(w.median)+"手・最長"+w.max+"手")};
 }
 private float moveSummaryH(){float h=10;for(String s:moveSummary())h+=lines(s,BODY,W,false).size()*LINE;return h;}
 private String strengthNote(){return "段級・レートが両者に書かれた"+stats.compared+"局（レート差"+KifuStats.RATING_EQUAL+"未満は同格）";}
 private String timesNote(){return "棒の高さ＝対局数、上の数字＝勝率（開始日時の記載がある棋譜）";}
 private String styleNote(){
  KifuStats s=stats;
  if(s.styled==0)return "判定できる対局がありません。平手で20手以上の棋譜について、序盤の飛車の位置と駒組みから判定します（"+s.unstyled+"局は対象外）。";
  return "平手で20手以上の自分の対局"+s.styled+"局を、最初の30手の飛車の位置（振り飛車か）と駒組みから判定"+(s.unstyled>0?"（短い・平手でない"+s.unstyled+"局は除く）":"")+"。タップで絞り込み";
 }
 private String openingsNote(){int written=0;for(KifuStats.Tally t:stats.openings.values())written+=t.games();return "戦型が書かれた棋譜"+written+"局（将棋ウォーズなど）。多い順";}
 private String openingsFooter(){return openingRows.more>0?"ほか"+openingRows.more+"種類":null;}
 private String groupsFooter(){return groupRows.more>0?"ほか"+groupRows.more+"件は「絞り込み」から選べます":null;}

 // ------------------------------------------------------------------ drawing

 @Override protected void onDraw(Canvas c){
  super.onDraw(c);c.save();c.scale(scale,scale);
  if(stats==null||stats.records==0)drawEmpty(c,8);
  else{
   drawSummary(c,ySummary);
   if(!stats.mine.isEmpty()){
    for(int i=0;i<headerY.size();i++)text(c,headerText.get(i),X0-4,headerY.get(i)[0]+27,SECTION,HEAD,Paint.Align.LEFT,true);
    drawInsights(c,yInsights);drawForm(c,yForm);drawBalance(c,yBalance);drawTrend(c,yTrend);if(!stats.months.isEmpty())drawMonths(c,yMonths);
    drawSides(c,ySides);drawMoves(c,yMoves);drawReasons(c,yReasons);
    if(stats.compared>0)drawRateCard(c,strengthRows,"相手の強さ別",strengthNote(),null);
    if(hasTimes())drawTimes(c,yTime);
    if(stats.styled==0){card(c,yStyleNote,hStyleNote,"戦型");sub(c,yStyleNote+HEADER,styleNote());}
    else{
     drawRateCard(c,formRows,"対局の形",styleNote(),null);drawRateCard(c,myRows,"自分の戦法",MY_NOTE,null);drawRateCard(c,opponentRows,"相手の戦法",OPPONENT_NOTE,null);
     if(stats.forms[KifuStats.AI_IBISHA].games()>0)drawRateCard(c,kindRows,"相居飛車の内訳",KINDS_NOTE,null);
    }
    if(!stats.openings.isEmpty())drawRateCard(c,openingRows,"棋譜に記載の戦型",openingsNote(),openingsFooter());
    drawRateCard(c,groupRows,"棋戦別",GROUPS_NOTE,groupsFooter());
   }
   Rect clip=c.getClipBounds();drawList(c,yList,clip.top,clip.bottom);
  }
  c.restore();
 }
 private void card(Canvas c,float y,float h,String title){
  paint.reset();paint.setAntiAlias(true);paint.setColor(CARD);RectF r=new RectF(L,y,R,y+h);c.drawRoundRect(r,10,10,paint);
  paint.setStyle(Paint.Style.STROKE);paint.setStrokeWidth(.8f);paint.setColor(0x66d8b46a);c.drawRoundRect(r,10,10,paint);
  if(title!=null)text(c,title,X0,y+27,TITLE,HEAD,Paint.Align.LEFT,true);
 }
 /** Card with its title and legend; returns the y below the header. */
 private float card(Canvas c,float y,float h,String title,int legend){
  card(c,y,h,title);if(legend==NO_LEGEND)return y+HEADER;
  if(legendInline(title,legend)){legend(c,X1-legendWidth(legend),y+26,legend);return y+HEADER;}
  legend(c,X0,y+58,legend);return y+HEADER+24;
 }
 /** Wrapped note under a card title; returns its height. */
 private float sub(Canvas c,float y,String note){if(note==null||note.isEmpty())return 0;List<String> l=lines(note,SM,W,false);for(int i=0;i<l.size();i++)text(c,l.get(i),X0,y+12+i*SUB_LINE,SM,INK2,Paint.Align.LEFT,false);return l.size()*SUB_LINE+6;}
 private void drawEmpty(Canvas c,float y){
  card(c,y,EMPTY_H,loaded?"コピーした棋譜がまだありません":"成績分析");
  if(!loaded){text(c,message,200,y+100,BODY,INK,Paint.Align.CENTER,false);return;}
  float ty=y+58;
  for(String p:new String[]{"ホームの「棋譜を貼り付け」から将棋ウォーズ・将棋倶楽部24・81道場・将棋クエスト・lishogiなどの棋譜を取り込むと、棋譜に載っている名前から自分の勝率・手数・先後・戦型を集計します。","アプリ内の対局は集計に含みません。"}){
   for(String line:lines(p,BODY,W,false)){text(c,line,X0,ty,BODY,p.startsWith("アプリ")?INK2:INK,Paint.Align.LEFT,false);ty+=LINE;}ty+=8;
  }
  if(withoutText>0)text(c,"本文のない以前の記録 "+withoutText+"件は分析できません",X0,y+EMPTY_H-14,SM,INK2,Paint.Align.LEFT,false);
 }

 // ---- overall record

 private void drawSummary(Canvas c,float y){
  card(c,y,hSummary,null);KifuStats s=stats;
  String who=accounts.isEmpty()?"自分の名前：未設定":"自分："+String.join("、",accounts);
  text(c,fit(who,LABEL,W,true),X0,y+26,LABEL,accounts.isEmpty()?HEAD:INK,Paint.Align.LEFT,true);
  List<String> scope=lines(scopeText(),SM,W,false);for(int i=0;i<scope.size();i++)text(c,scope.get(i),X0,y+46+i*18,SM,INK2,Paint.Align.LEFT,false);
  float top=y+46+(scope.size()-1)*18+12;
  if(s.mine.isEmpty()){
   text(c,accounts.isEmpty()?"自分のアカウント名を選んでください":"選んだ名前の対局が見つかりません",200,top+36,17,Color.WHITE,Paint.Align.CENTER,true);
   text(c,"ここをタップ、または上の「自分の名前」から設定",200,top+62,BODY,INK2,Paint.Align.CENTER,false);
   if(!accounts.isEmpty())text(c,fit("名前が一致しない棋譜 "+s.unmatched+"局"+(s.bothMatched>0?"・先後とも一致 "+s.bothMatched+"局":""),SM,W,false),200,top+86,SM,INK2,Paint.Align.CENTER,false);
   return;
  }
  // Donut of wins and losses (the win rate's own denominator), the rate in its centre.
  float cx=66,cy=top+56;donut(c,cx,cy,44,13,s.all);
  text(c,KifuStats.percent(s.all.rate()),cx,cy+6,19,Color.WHITE,Paint.Align.CENTER,true);
  text(c,"勝率",cx,cy+24,XS,INK2,Paint.Align.CENTER,false);
  float x=134;swatch(c,x,top+30,WIN);String wins=s.all.wins+"勝";text(c,wins,x+15,top+44,28,Color.WHITE,Paint.Align.LEFT,true);
  float lx=x+15+textWidth(wins,28,true)+12;swatch(c,lx,top+30,LOSS);text(c,s.all.losses+"敗",lx+15,top+44,28,Color.WHITE,Paint.Align.LEFT,true);
  text(c,fit("引分 "+s.all.draws+"・中断/結果なし "+s.all.other,SM,X1-x,false),x,top+70,SM,INK2,Paint.Align.LEFT,false);
  String streak=s.streak>0?s.streak+"連勝中":s.streak<0?(-s.streak)+"連敗中":"なし";
  float cw=(W-3*8)/4,chips=top+112;
  chip(c,X0,chips,cw,"直近"+KifuStats.LAST+"局",s.last.decided()==0?"―":KifuStats.percent(s.last.rate()),s.last.decided()==0?"":s.last.wins+"勝"+s.last.losses+"敗");
  chip(c,X0+(cw+8),chips,cw,"いま",streak,"");
  chip(c,X0+2*(cw+8),chips,cw,"最長連勝",s.longestWins+"局","");
  chip(c,X0+3*(cw+8),chips,cw,"最長連敗",s.longestLosses+"局","");
  List<String> foot=lines(footText(),SM,W,false);float fy=chips+60+12;
  for(int i=0;i<foot.size();i++)text(c,foot.get(i),X0,fy+12+i*17,SM,INK2,Paint.Align.LEFT,false);
 }
 private void chip(Canvas c,float x,float y,float w,String label,String value,String note){
  paint.reset();paint.setAntiAlias(true);paint.setColor(CHIP);c.drawRoundRect(new RectF(x,y,x+w,y+60),7,7,paint);
  text(c,fit(label,XS,w-14,false),x+8,y+18,XS,INK2,Paint.Align.LEFT,false);
  text(c,fit(value,18,w-14,true),x+8,y+40,18,Color.WHITE,Paint.Align.LEFT,true);
  if(!note.isEmpty())text(c,fit(note,XS,w-14,false),x+8,y+55,XS,INK2,Paint.Align.LEFT,false);
 }
 private void drawInsights(Canvas c,float y){
  card(c,y,hInsights,"ひとことで");text(c,"棋譜から自動でまとめています",X1,y+27,XS,INK2,Paint.Align.RIGHT,false);
  for(int i=0;i<insightLines.size();i++)text(c,insightLines.get(i),X0,y+58+i*LINE,BODY,INK,Paint.Align.LEFT,false);
 }

 // ---- recent form

 private void drawForm(Canvas c,float y){
  KifuStats s=stats;KifuStats.Tally t=new KifuStats.Tally();for(KifuStats.Mine m:s.recent)t.add(m.result);
  card(c,y,FORM_TOP+FORM_CELL+30,"直近"+s.recent.size()+"局の勝ち負け");
  text(c,t.wins+"勝"+t.losses+"敗"+(t.draws+t.other>0?"・他"+(t.draws+t.other):""),X1,y+27,BODY,INK,Paint.Align.RIGHT,true);
  float w=formWidth(),top=y+FORM_TOP;
  for(int i=0;i<KifuStats.RECENT;i++){
   float x=formX(i);RectF r=new RectF(x,top,x+w,top+FORM_CELL);paint.reset();paint.setAntiAlias(true);
   if(i>=s.recent.size()){paint.setStyle(Paint.Style.STROKE);paint.setStrokeWidth(.8f);paint.setColor(TRACK);c.drawRoundRect(r,3,3,paint);continue;}
   int result=s.recent.get(i).result;paint.setColor(result==KifuStats.WIN?WIN:result==KifuStats.LOSS?LOSS:NEUTRAL);c.drawRoundRect(r,3,3,paint);
   text(c,result==KifuStats.WIN?"勝":result==KifuStats.LOSS?"負":result==KifuStats.DRAW?"分":"他",x+w/2,top+19,XS,Color.WHITE,Paint.Align.CENTER,true);
  }
  float by=top+FORM_CELL+20;
  text(c,"← 古い",X0,by,XS,INK2,Paint.Align.LEFT,false);
  text(c,"マスをタップでその対局",200,by,XS,INK2,Paint.Align.CENTER,false);
  text(c,"新しい →",X1,by,XS,INK2,Paint.Align.RIGHT,false);
 }
 private void drawBalance(Canvas c,float y){
  int[] b=stats.balance;int n=b.length,now=n==0?0:b[n-1];
  card(c,y,hBalance,"勝ち越し数の推移");
  text(c,n==0?"":"いま "+KifuStats.signed(now)+(now>0?"（勝ち越し）":now<0?"（負け越し）":"（五分）"),X1,y+27,BODY,INK,Paint.Align.RIGHT,true);
  float top=y+HEADER+sub(c,y+HEADER,balanceNote())+8;
  RectF chart=new RectF(46,top,378,top+116);
  if(n<2){text(c,"勝ち・負けが2局以上になると表示します",chart.centerX(),chart.centerY()+5,BODY,INK2,Paint.Align.CENTER,false);return;}
  int hi=0,lo=0;for(int v:b){hi=Math.max(hi,v);lo=Math.min(lo,v);}if(hi==lo)hi=lo+1;
  float[] xs=new float[n+1],ys=new float[n+1];
  for(int i=0;i<=n;i++){int v=i==0?0:b[i-1];xs[i]=chart.left+chart.width()*i/n;ys[i]=chart.top+chart.height()*(hi-v)/(float)(hi-lo);}
  float zero=chart.top+chart.height()*hi/(float)(hi-lo);
  for(int v:new int[]{hi,lo}){if(v==0)continue;float py=chart.top+chart.height()*(hi-v)/(float)(hi-lo);paint.reset();paint.setColor(GRID);paint.setStrokeWidth(.6f);c.drawLine(chart.left,py,chart.right,py,paint);text(c,KifuStats.signed(v),chart.left-5,py+4,XS,INK2,Paint.Align.RIGHT,false);}
  Path area=new Path();area.moveTo(xs[0],zero);for(int i=0;i<=n;i++)area.lineTo(xs[i],ys[i]);area.lineTo(xs[n],zero);area.close();
  paint.reset();paint.setAntiAlias(true);
  c.save();c.clipRect(chart.left,chart.top-2,chart.right,zero);paint.setColor((WIN&0x00ffffff)|0x66000000);c.drawPath(area,paint);c.restore();
  c.save();c.clipRect(chart.left,zero,chart.right,chart.bottom+2);paint.setColor((LOSS&0x00ffffff)|0x66000000);c.drawPath(area,paint);c.restore();
  paint.reset();paint.setColor(BASE);paint.setStrokeWidth(1);c.drawLine(chart.left,zero,chart.right,zero,paint);text(c,"0",chart.left-5,zero+4,XS,INK2,Paint.Align.RIGHT,false);
  Path line=new Path();line.moveTo(xs[0],ys[0]);for(int i=1;i<=n;i++)line.lineTo(xs[i],ys[i]);
  paint.reset();paint.setAntiAlias(true);paint.setStyle(Paint.Style.STROKE);paint.setStrokeJoin(Paint.Join.ROUND);paint.setStrokeCap(Paint.Cap.ROUND);paint.setStrokeWidth(2);paint.setColor(INK);c.drawPath(line,paint);
  int dot=now>0?WIN:now<0?LOSS:NEUTRAL;paint.reset();paint.setAntiAlias(true);paint.setColor(CARD);c.drawCircle(xs[n],ys[n],5,paint);paint.setColor(dot);c.drawCircle(xs[n],ys[n],3.8f,paint);
  // The final value beside its dot, on the side the line does not come from.
  boolean below=ys[n-1]<ys[n]?ys[n]+18<chart.bottom+10:ys[n]<chart.top+16;
  text(c,KifuStats.signed(now),xs[n]-8,below?ys[n]+18:ys[n]-8,BODY,INK,Paint.Align.RIGHT,true);
  text(c,"開始"+(stats.firstDate.isEmpty()?"":" "+dateOnly(stats.firstDate)),chart.left,chart.bottom+19,XS,INK2,Paint.Align.LEFT,false);
  text(c,n+"局目"+(stats.lastDate.isEmpty()?"":" "+dateOnly(stats.lastDate)),chart.right,chart.bottom+19,XS,INK2,Paint.Align.RIGHT,false);
  text(c,"引分・中断・結果なしは数えません",chart.left,chart.bottom+37,XS,INK2,Paint.Align.LEFT,false);
 }
 private void drawTrend(Canvas c,float y){
  card(c,y,hTrend,"勝率の推移（古い順）");int n=stats.rolling.length;
  float lx=X0,ly=y+56;paint.reset();paint.setAntiAlias(true);paint.setColor(WIN);paint.setStrokeWidth(2.4f);c.drawLine(lx,ly-4,lx+18,ly-4,paint);
  String rolling="直近"+KifuStats.ROLLING+"局";text(c,rolling,lx+24,ly,SM,INK,Paint.Align.LEFT,false);
  float dx=lx+24+textWidth(rolling,SM,false)+16;
  paint.reset();paint.setAntiAlias(true);paint.setColor(NEUTRAL);paint.setStrokeWidth(2);paint.setPathEffect(new DashPathEffect(new float[]{4,3},0));c.drawLine(dx,ly-4,dx+18,ly-4,paint);paint.setPathEffect(null);
  text(c,"通算",dx+24,ly,SM,INK,Paint.Align.LEFT,false);text(c,n+"局",X1,y+27,BODY,INK2,Paint.Align.RIGHT,false);
  RectF chart=new RectF(46,y+72,378,y+72+116);
  for(int p:new int[]{0,50,100}){
   float py=chart.bottom-chart.height()*p/100f;paint.reset();paint.setColor(p==50?BASE:GRID);paint.setStrokeWidth(.7f);
   if(p==50)paint.setPathEffect(new DashPathEffect(new float[]{3,3},0));c.drawLine(chart.left,py,chart.right,py,paint);paint.setPathEffect(null);
   text(c,p+"%",chart.left-5,py+4,XS,INK2,Paint.Align.RIGHT,false);
  }
  if(n<2){text(c,"勝ち・負けが2局以上になると表示します",chart.centerX(),chart.centerY()+5,BODY,INK2,Paint.Align.CENTER,false);return;}
  c.save();c.clipRect(chart.left-2,chart.top-2,chart.right+2,chart.bottom+2);
  line(c,chart,stats.cumulative,NEUTRAL,2,true);line(c,chart,stats.rolling,WIN,2.4f,false);c.restore();
  float lastX=chart.right,lastY=chart.bottom-chart.height()*(float)stats.rolling[n-1];
  paint.reset();paint.setAntiAlias(true);paint.setColor(CARD);c.drawCircle(lastX,lastY,5,paint);paint.setColor(WIN);c.drawCircle(lastX,lastY,3.8f,paint);
  text(c,KifuStats.whole(stats.rolling[n-1]),lastX-8,lastY<chart.top+18?lastY+18:lastY-8,BODY,INK,Paint.Align.RIGHT,true);
  text(c,"1局目"+(stats.firstDate.isEmpty()?"":" "+dateOnly(stats.firstDate)),chart.left,chart.bottom+19,XS,INK2,Paint.Align.LEFT,false);
  text(c,n+"局目"+(stats.lastDate.isEmpty()?"":" "+dateOnly(stats.lastDate)),chart.right,chart.bottom+19,XS,INK2,Paint.Align.RIGHT,false);
  text(c,fit("引分・中断・結果なしを除く。日時のない棋譜は保存した順",XS,X1-X0,false),X0,chart.bottom+37,XS,INK2,Paint.Align.LEFT,false);
 }
 private void line(Canvas c,RectF chart,double[] values,int color,float width,boolean dashed){
  Path path=new Path();int n=values.length;
  for(int i=0;i<n;i++){float x=chart.left+chart.width()*i/(n-1),y=chart.bottom-chart.height()*(float)values[i];if(i==0)path.moveTo(x,y);else path.lineTo(x,y);}
  paint.reset();paint.setAntiAlias(true);paint.setStyle(Paint.Style.STROKE);paint.setStrokeJoin(Paint.Join.ROUND);paint.setStrokeCap(Paint.Cap.ROUND);paint.setColor(color);paint.setStrokeWidth(width);
  if(dashed)paint.setPathEffect(new DashPathEffect(new float[]{4,3},0));c.drawPath(path,paint);paint.setPathEffect(null);paint.setStyle(Paint.Style.FILL);
 }
 private void drawMonths(Canvas c,float y){
  float top=card(c,y,hMonths,"月別の成績",WITH_REST);top+=sub(c,top,monthsNote());
  RectF chart=new RectF(36,top+22,X1,top+22+96);
  ArrayList<String> keys=new ArrayList<>(stats.months.keySet());int max=1;for(KifuStats.Tally t:stats.months.values())max=Math.max(max,t.games());
  int most=niceMax(max);gridY(c,chart,most);
  float group=chart.width()/keys.size(),bw=Math.min(26,group*.56f);String year="";
  for(int i=0;i<keys.size();i++){
   KifuStats.Tally t=stats.months.get(keys.get(i));float cx=chart.left+group*(i+.5f);
   float columnTop=stack(c,cx-bw/2,cx+bw/2,chart,most,t);
   text(c,KifuStats.whole(t.rate()),cx,columnTop-5,XS,INK,Paint.Align.CENTER,true);
   String k=keys.get(i);text(c,Integer.parseInt(k.substring(5))+"月",cx,chart.bottom+18,SM,INK,Paint.Align.CENTER,false);
   if(!k.substring(0,4).equals(year)){year=k.substring(0,4);text(c,year+"年",cx,chart.bottom+34,XS,INK2,Paint.Align.CENTER,false);}
  }
 }
 /** Stacked column of wins (bottom), losses and the rest; returns the column's top. */
 private float stack(Canvas c,float x0,float x1,RectF chart,int top,KifuStats.Tally t){
  int[] parts={t.wins,t.losses,t.draws+t.other},colors={WIN,LOSS,NEUTRAL};int last=-1;for(int i=0;i<3;i++)if(parts[i]>0)last=i;
  float base=chart.bottom,unit=chart.height()/top;
  for(int i=0;i<3;i++){
   if(parts[i]==0)continue;float h=unit*parts[i],y0=base-h;paint.reset();paint.setAntiAlias(true);paint.setColor(colors[i]);
   if(i==last){c.drawRoundRect(new RectF(x0,y0,x1,base),3,3,paint);c.drawRect(x0,Math.max(y0,base-3),x1,base,paint);}
   else c.drawRect(x0,y0+Math.min(1.5f,h/3),x1,base,paint);
   base=y0;
  }
  return base;
 }

 // ---- how games are won and lost

 private void drawSides(Canvas c,float y){
  KifuStats s=stats;float top=card(c,y,hSides,"先手・後手別の勝率",WIN_LOSS);top+=sub(c,top,sidesNote());
  side(c,108,top,"▲ 先手",s.sente);side(c,292,top,"△ 後手",s.gote);
 }
 private void side(Canvas c,float cx,float top,String label,KifuStats.Tally t){
  text(c,label,cx,top+18,LABEL,Color.WHITE,Paint.Align.CENTER,true);
  donut(c,cx,top+72,38,12,t);
  text(c,KifuStats.percent(t.rate()),cx,top+78,17,Color.WHITE,Paint.Align.CENTER,true);
  text(c,t.games()==0?"対局なし":t.wins+"勝"+t.losses+"敗"+(t.draws+t.other>0?"・他"+(t.draws+t.other):""),cx,top+138,BODY,INK,Paint.Align.CENTER,false);
 }
 private void drawMoves(Canvas c,float y){
  KifuStats s=stats;float top=card(c,y,hMoves,MOVES_TITLE,WIN_LOSS);top+=sub(c,top,movesNote());
  float center=192,rateX=364;int max=1;for(int i=0;i<KifuStats.BUCKETS.length;i++)max=Math.max(max,Math.max(s.winBuckets[i],s.lossBuckets[i]));
  text(c,"← 負け",center-36,top+14,SM,INK,Paint.Align.RIGHT,true);text(c,"手数",center,top+14,SM,INK2,Paint.Align.CENTER,false);text(c,"勝ち →",center+36,top+14,SM,INK,Paint.Align.LEFT,true);text(c,"勝率",rateX,top+14,SM,INK2,Paint.Align.CENTER,false);
  float unit=Math.min((center-36-X0-26)/max,(rateX-26-(center+36)-22)/max);
  for(int i=0;i<KifuStats.BUCKETS.length;i++){
   float row=top+22+i*MOVE_ROW,b0=row+7,b1=row+19;int lo=s.lossBuckets[i],wi=s.winBuckets[i];
   if(i%2==0){paint.reset();paint.setColor(STRIPE);c.drawRect(X0-2,row,X1+2,row+MOVE_ROW,paint);}
   text(c,KifuStats.BUCKETS[i],center,row+18,SM,INK,Paint.Align.CENTER,false);
   if(lo>0){float x=center-34-unit*lo;bar(c,x,b0,center-34,b1,LOSS);text(c,""+lo,x-4,row+18,SM,INK,Paint.Align.RIGHT,true);}
   if(wi>0){float x=center+34+unit*wi;bar(c,center+34,b0,x,b1,WIN);text(c,""+wi,x+4,row+18,SM,INK,Paint.Align.LEFT,true);}
   text(c,lo+wi==0?"―":KifuStats.whole(wi/(double)(lo+wi)),rateX,row+18,SM,lo+wi==0?INK2:INK,Paint.Align.CENTER,false);
  }
  float by=top+22+KifuStats.BUCKETS.length*MOVE_ROW+8;
  for(String line:moveSummary())for(String part:lines(line,BODY,W,false)){by+=LINE;text(c,part,X0,by-6,BODY,Color.WHITE,Paint.Align.LEFT,false);}
 }
 private void drawReasons(Canvas c,float y){
  card(c,y,hReasons,"終局の内訳");float top=y+HEADER;
  swatch(c,X0,top+9,LOSS);text(c,"負けた理由",X0+15,top+19,LABEL,INK,Paint.Align.LEFT,true);
  reasons(c,top+28,stats.lossReasons,stats.all.losses,LOSS);
  float second=top+30+reasonRowsLoss*REASON_ROW;
  swatch(c,X0,second+9,WIN);text(c,"勝った理由",X0+15,second+19,LABEL,INK,Paint.Align.LEFT,true);
  reasons(c,second+28,stats.winReasons,stats.all.wins,WIN);
 }
 private void reasons(Canvas c,float y,LinkedHashMap<String,Integer> counts,int total,int color){
  if(counts.isEmpty()){text(c,"なし",X0,y+19,BODY,INK2,Paint.Align.LEFT,false);return;}
  ArrayList<Map.Entry<String,Integer>> rows=new ArrayList<>(counts.entrySet());
  int max=rows.get(0).getValue(),shown=Math.min(MAX_REASONS,rows.size()),rest=0;
  for(int i=MAX_REASONS-1;i<rows.size()&&rows.size()>MAX_REASONS;i++)rest+=rows.get(i).getValue();
  for(int i=0;i<shown;i++){
   boolean folded=rows.size()>MAX_REASONS&&i==MAX_REASONS-1;String label=folded?"その他":rows.get(i).getKey();int n=folded?rest:rows.get(i).getValue();
   float row=y+i*REASON_ROW;text(c,fit(label,BODY,104,false),X0,row+19,BODY,Color.WHITE,Paint.Align.LEFT,false);
   float b0=128,b1=296;bar(c,b0,row+9,b0+Math.max(3,(b1-b0)*n/(float)Math.max(max,1)),row+21,color);
   text(c,n+"局 "+KifuStats.share(n,total)+"%",X1,row+19,SM,INK,Paint.Align.RIGHT,false);
  }
 }

 // ---- opponents, timing, 戦型 and events

 private void drawRateCard(Canvas c,Rows rows,String title,String note,String footer){
  float top=card(c,rows.y,rows.h,title,WIN_LOSS);sub(c,top,note);
  for(int i=0;i<rows.size();i++)rateRow(c,rows.top+i*RATE_ROW,rows.labels.get(i),rows.tallies.get(i),rows.filters.get(i)!=null);
  if(footer!=null)text(c,footer,X0,rows.top+rows.size()*RATE_ROW+14,SM,INK2,Paint.Align.LEFT,false);
 }
 private void drawTimes(Canvas c,float y){
  KifuStats s=stats;float top=card(c,y,hTime,"時間帯・曜日別",WITH_REST);top+=sub(c,top,timesNote());
  int max=1;for(KifuStats.Tally t:s.timeBands)max=Math.max(max,t.games());for(KifuStats.Tally t:s.weekdays)max=Math.max(max,t.games());int most=niceMax(max);
  text(c,"時間帯",X0,top+14,SM,INK,Paint.Align.LEFT,true);
  RectF bands=new RectF(36,top+40,X1,top+120);gridY(c,bands,most);
  float g=bands.width()/4,bw=Math.min(34,g*.5f);
  for(int k=0;k<4;k++){
   float cx=bands.left+g*(k+.5f);KifuStats.Tally t=s.timeBands[k];float topY=stack(c,cx-bw/2,cx+bw/2,bands,most,t);
   if(t.games()>0)text(c,KifuStats.whole(t.rate()),cx,topY-5,XS,INK,Paint.Align.CENTER,true);
   text(c,KifuStats.TIME_BANDS[k],cx,bands.bottom+18,SM,INK,Paint.Align.CENTER,false);text(c,KifuStats.TIME_HOURS[k],cx,bands.bottom+34,XS,INK2,Paint.Align.CENTER,false);
  }
  float wy=bands.bottom+52;text(c,"曜日",X0,wy+14,SM,INK,Paint.Align.LEFT,true);
  RectF days=new RectF(36,wy+40,X1,wy+120);gridY(c,days,most);
  g=days.width()/7;bw=Math.min(28,g*.5f);
  for(int k=0;k<7;k++){
   float cx=days.left+g*(k+.5f);KifuStats.Tally t=s.weekdays[k];float topY=stack(c,cx-bw/2,cx+bw/2,days,most,t);
   if(t.games()>0)text(c,KifuStats.whole(t.rate()),cx,topY-5,XS,INK,Paint.Align.CENTER,true);
   text(c,KifuStats.WEEKDAYS[k],cx,days.bottom+18,SM,INK,Paint.Align.CENTER,false);
  }
  if(s.untimed>0)text(c,"時刻のない棋譜"+s.untimed+"局は時間帯に含みません",X0,days.bottom+40,XS,INK2,Paint.Align.LEFT,false);
 }
 /** Label and the record on the first line; under them a 100% bar of wins and losses with a 50% tick. */
 private void rateRow(Canvas c,float row,String label,KifuStats.Tally t,boolean tappable){
  String rate=KifuStats.whole(t.rate()),record=t.wins+"勝"+t.losses+"敗"+(t.draws+t.other>0?"他"+(t.draws+t.other):"");
  float rw=textWidth(rate,LABEL,true),recordW=textWidth(record,SM,false);
  text(c,rate,X1,row+18,LABEL,Color.WHITE,Paint.Align.RIGHT,true);
  text(c,record,X1-rw-8,row+18,SM,INK2,Paint.Align.RIGHT,false);
  float labelW=W-rw-recordW-20-(tappable?14:0);String shown=fit(label,LABEL,labelW,false);
  text(c,shown,X0,row+18,LABEL,Color.WHITE,Paint.Align.LEFT,false);
  if(tappable)text(c,"›",X0+textWidth(shown,LABEL,false)+6,row+18,LABEL,INK2,Paint.Align.LEFT,true);
  float x0=X0,x1=X1,b0=row+26,b1=row+36;int d=t.decided();
  if(d==0)bar(c,x0,b0,x1,b1,TRACK);
  else{
   float gap=t.wins>0&&t.losses>0?2:0,w=(x1-x0-gap)*t.wins/d;
   if(t.wins>0)bar(c,x0,b0,x0+w,b1,WIN);if(t.losses>0)bar(c,x0+w+gap,b0,x1,b1,LOSS);
  }
  paint.reset();paint.setColor(0xffe9e2d6);paint.setStrokeWidth(1.2f);float mid=(x0+x1)/2;c.drawLine(mid,b0-3,mid,b1+3,paint);
 }

 // ---- list

 private void drawList(Canvas c,float y,float clipTop,float clipBottom){
  List<KifuStats.Entry> listed=stats.listed;float h=listTop-y+Math.max(1,listed.size())*ROW+10;card(c,y,h,"コピーした棋譜（新しい順）");
  text(c,"タップで詳細・検討",X1,y+27,XS,INK2,Paint.Align.RIGHT,false);
  if(listed.isEmpty()){text(c,"この条件の棋譜はありません",200,listTop+34,BODY,INK2,Paint.Align.CENTER,false);return;}
  int first=Math.max(0,(int)((clipTop-listTop)/ROW)-1),last=Math.min(listed.size()-1,(int)((clipBottom-listTop)/ROW)+1);
  for(int i=first;i<=last;i++){
   KifuStats.Entry e=listed.get(i);KifuParser.Game g=e.game;int side=listedSide[i];float row=listTop+i*ROW;boolean mine=side==KifuParser.BLACK||side==KifuParser.WHITE;
   paint.reset();paint.setColor(0xff4a3a32);paint.setStrokeWidth(.6f);c.drawLine(X0,row,X1,row,paint);
   String badge;int color;
   if(mine){int result=new KifuStats.Mine(e,side).result;badge=result==KifuStats.WIN?"勝":result==KifuStats.LOSS?"負":result==KifuStats.DRAW?"分":"他";color=result==KifuStats.WIN?WIN:result==KifuStats.LOSS?LOSS:NEUTRAL;}
   else{badge="―";color=0xff3d302a;}
   paint.reset();paint.setAntiAlias(true);paint.setColor(color);c.drawRoundRect(new RectF(X0,row+14,X0+32,row+46),4,4,paint);
   text(c,badge,X0+16,row+36,16,Color.WHITE,Paint.Align.CENTER,true);
   float tx=X0+42,tw=X1-tx-86;
   text(c,fit((g.dateText.isEmpty()?"日時なし":g.dateText)+"  "+g.group(),XS,tw,false),tx,row+17,XS,INK2,Paint.Align.LEFT,false);
   String players=mine?(side==KifuParser.BLACK?"▲先手":"△後手")+"（自分） vs "+name(g.player(-side)):"▲"+name(g.black)+"  △"+name(g.white);
   text(c,fit(players,LABEL,tw,true),tx,row+36,LABEL,Color.WHITE,Paint.Align.LEFT,true);
   text(c,fit(styleLabel(e,side),XS,tw,false),tx,row+53,XS,INK2,Paint.Align.LEFT,false);
   text(c,g.moves+"手",X1,row+24,BODY,Color.WHITE,Paint.Align.RIGHT,true);
   text(c,fit(g.outcome==KifuParser.UNKNOWN?"結果なし":g.reason,SM,80,false),X1,row+44,SM,INK2,Paint.Align.RIGHT,false);
  }
 }
 /** The judged 戦型 of a listed game in one line, from the user's side when it is the user's game. */
 static String styleLabel(KifuStats.Entry e,int side){
  KifuOpening o=e.opening;if(o==null)return "戦型：判定なし";
  if(o.kind>=0)return "戦型："+KifuOpening.KINDS[o.kind]+(o.kind==KifuOpening.OTHER?"":"（相居飛車）");
  if(side==KifuParser.BLACK||side==KifuParser.WHITE)return "戦型：自分 "+KifuOpening.STYLES[o.style(side)]+" × 相手 "+KifuOpening.STYLES[o.style(-side)];
  return "戦型：▲"+KifuOpening.STYLES[o.black]+" × △"+KifuOpening.STYLES[o.white];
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
   float py=chart.bottom-chart.height()*i/4;paint.reset();paint.setColor(i==0?BASE:GRID);paint.setStrokeWidth(i==0?1:.6f);c.drawLine(chart.left,py,chart.right,py,paint);
   if(i%2==0&&top*i%4==0)text(c,String.valueOf(top*i/4),chart.left-5,py+4,XS,INK2,Paint.Align.RIGHT,false);
  }
 }
 /** 勝ち・負け (and 引分・他) legend starting at x. */
 private void legend(Canvas c,float x,float baseline,int kind){
  String[] t=kind==WITH_REST?new String[]{"勝ち","負け","引分・他"}:new String[]{"勝ち","負け"};int[] colors={WIN,LOSS,NEUTRAL};
  for(int i=0;i<t.length;i++){swatch(c,x,baseline-9.5f,colors[i]);text(c,t[i],x+14,baseline,SM,INK,Paint.Align.LEFT,false);x+=14+textWidth(t[i],SM,false)+10;}
 }
 private void swatch(Canvas c,float x,float y,int color){paint.reset();paint.setAntiAlias(true);paint.setColor(color);c.drawRoundRect(new RectF(x,y,x+10,y+10),2,2,paint);}
 private void bar(Canvas c,float x0,float y0,float x1,float y1,int color){if(x1<=x0)return;paint.reset();paint.setAntiAlias(true);paint.setColor(color);float r=Math.min(3,(x1-x0)/2);c.drawRoundRect(new RectF(x0,y0,x1,y1),r,r,paint);}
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
 /** Wrapped lines, measured once per layout. */
 List<String> lines(String s,float size,float width,boolean bold){String k=size+"|"+width+"|"+bold+"|"+s;List<String> l=wrapped.get(k);if(l==null){l=wrap(s,size,width,bold);wrapped.put(k,l);}return l;}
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
