package com.presentsoft.shogi3minutes;

import android.app.AlertDialog;
import android.content.*;
import android.graphics.*;
import android.net.Uri;
import android.text.InputType;
import android.view.Gravity;
import android.widget.*;
import java.io.*;
import java.util.*;
import java.util.concurrent.*;

/**
 * 棋譜分析 mode. Imports copied/downloaded records (clipboard, typed text, files, ZIP), lets the user
 * pick their own account names from the players found in the records, and draws personal results:
 * win rate, sente/gote, number of moves of losses and wins, how games ended, the win-rate trend,
 * per event/site, and the list of games. Coordinates use the board view's 400-unit-wide space.
 */
final class RecordsScreen {
 static final int PICK_FILES=4101;
 static final float BAR=32,CONTENT_TOP=40,L=4,R=396;
 static final int WIN=0xff338ced,LOSS=0xffe76624,NEUTRAL=0xff8f8a84,TRACK=0xff4a4d50,PLOT=0xff172332,PLOT_GRID=0xff34414f;
 static final int INK=0xfff6f1ea,INK2=0xffcac4bb,HEAD=0xffffe3ae;
 static final float SUMMARY_H=124,MOVES_H=206,TREND_H=178,ROW=31,GROUP_ROW=23,EMPTY_H=236;
 static final int MAX_GROUPS=12,MAX_REASONS=6;

 final MainActivity activity;
 final MainActivity.BoardView v;
 final KifuLibrary library;
 final ExecutorService io=Executors.newSingleThreadExecutor();
 volatile boolean loaded;
 boolean busy;
 String loadError,status="";
 final ArrayList<String> accounts=new ArrayList<>();
 String filter="";
 KifuStats stats;
 List<KifuLibrary.Entry> listed=Collections.emptyList();
 int[] listedSide=new int[0];
 KifuLibrary.AddResult lastImport;
 int importsCompleted;
 float contentHeight=720,ySummary,ySides,yMoves,yReasons,yTrend,yGroups,yList,listTop,yEmpty;
 int sideRows,reasonRows;
 final ArrayList<String> groupNames=new ArrayList<>();

 RecordsScreen(MainActivity activity,MainActivity.BoardView view){
  this.activity=activity;v=view;
  library=new KifuLibrary(new File(activity.getFilesDir(),"kifu_library.bin"));
  SharedPreferences p=activity.getPreferences(Context.MODE_PRIVATE);
  for(String a:p.getString("kifu_accounts","").split("\n"))if(!KifuParser.trim(a).isEmpty())accounts.add(KifuParser.trim(a));
  filter=p.getString("kifu_filter","");
  recompute();
  io.execute(()->{
   String error=null;
   try{library.load();}catch(IOException e){error=e.getMessage();android.util.Log.e("Shogi","Kifu library",e);}
   String failure=error;
   v.post(()->{loadError=failure;loaded=true;recompute();v.invalidate();});
  });
 }

 // ------------------------------------------------------------------ state

 void recompute(){
  List<KifuLibrary.Entry> entries=loaded?library.entries():Collections.<KifuLibrary.Entry>emptyList();
  stats=KifuStats.compute(entries,accounts,filter);
  ArrayList<KifuLibrary.Entry> list=new ArrayList<>();
  for(KifuLibrary.Entry e:KifuStats.newestFirst(entries))if(KifuStats.accepts(e.game,filter))list.add(e);
  listed=list;listedSide=new int[list.size()];
  for(int i=0;i<list.size();i++)listedSide[i]=KifuStats.side(list.get(i).game,accounts);
  layout();
 }
 void layout(){
  float y=CONTENT_TOP;
  if(!loaded||stats.imported==0){yEmpty=y;contentHeight=Math.max(v.H,y+EMPTY_H+12);clampScroll();return;}
  ySummary=y;y+=SUMMARY_H+8;
  if(!stats.mine.isEmpty()){
   ySides=y;sideRows=2+(stats.uwate.games()>0?1:0)+(stats.shitate.games()>0?1:0);y+=36+sideRows*26+8;
   yMoves=y;y+=MOVES_H+8;
   reasonRows=Math.max(1,Math.max(Math.min(MAX_REASONS,stats.lossReasons.size()),Math.min(MAX_REASONS,stats.winReasons.size())));
   yReasons=y;y+=44+reasonRows*20+8;
   yTrend=y;y+=TREND_H+8;
   groupNames.clear();for(String g:stats.groups.keySet()){if(groupNames.size()==MAX_GROUPS)break;groupNames.add(g);}
   yGroups=y;y+=40+groupNames.size()*GROUP_ROW+(stats.groups.size()>MAX_GROUPS?14:0)+8;
  }
  yList=y;listTop=y+38;y=listTop+Math.max(1,listed.size())*ROW+12;
  contentHeight=Math.max(v.H,y+8);clampScroll();
 }
 float maxScroll(){return Math.max(0,contentHeight-v.H);}
 void clampScroll(){v.studyScroll=Math.max(0,Math.min(v.studyScroll,maxScroll()));}
 void savePreferences(){
  activity.getPreferences(Context.MODE_PRIVATE).edit().putString("kifu_accounts",String.join("\n",accounts)).putString("kifu_filter",filter).apply();
 }
 void persist(){io.execute(()->{try{library.save();}catch(IOException e){android.util.Log.e("Shogi","Kifu save failed",e);v.post(()->message("保存できませんでした",String.valueOf(e.getMessage())));}});}
 void shutdown(){io.shutdown();}

 // ------------------------------------------------------------------ import

 void addMenu(){
  if(!loaded||busy)return;
  ArrayList<String> items=new ArrayList<>(Arrays.asList("クリップボードから貼り付け","テキストを貼り付けて追加","ファイルから読み込み（複数・ZIP可）"));
  if(library.size()>0)items.add("取り込んだ棋譜をすべて削除");
  show(new AlertDialog.Builder(activity).setTitle("棋譜を追加").setItems(items.toArray(new String[0]),(d,k)->{
   if(k==0)importClipboard();else if(k==1)textDialog();else if(k==2)pickFiles();else confirmClear();
  }).setNegativeButton("閉じる",null).create());
 }
 void importClipboard(){
  ClipboardManager cm=(ClipboardManager)activity.getSystemService(Context.CLIPBOARD_SERVICE);
  StringBuilder text=new StringBuilder();ClipData clip=cm==null?null:cm.getPrimaryClip();
  if(clip!=null)for(int i=0;i<clip.getItemCount();i++){CharSequence t=clip.getItemAt(i).coerceToText(activity);if(t!=null)text.append(t).append('\n');}
  if(text.toString().trim().isEmpty()){message("クリップボードが空です","将棋アプリやサイトで棋譜をコピーしてから、もう一度お試しください。");return;}
  importTexts(Collections.singletonList(text.toString()),Collections.<String>emptyList());
 }
 void textDialog(){
  EditText edit=new EditText(activity);
  edit.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_MULTI_LINE|InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
  edit.setMinLines(6);edit.setMaxLines(12);edit.setGravity(Gravity.TOP|Gravity.START);edit.setTextSize(13);
  edit.setHint("KIF・KI2・CSA形式の棋譜を貼り付け（複数局まとめて可）");
  FrameLayout box=new FrameLayout(activity);int pad=dp(18);box.setPadding(pad,dp(8),pad,0);box.addView(edit);
  show(new AlertDialog.Builder(activity).setTitle("棋譜を貼り付け").setView(box)
   .setPositiveButton("追加",(d,k)->importTexts(Collections.singletonList(edit.getText().toString()),Collections.<String>emptyList()))
   .setNegativeButton("キャンセル",null).create());
 }
 void pickFiles(){
  Intent intent=new Intent(Intent.ACTION_OPEN_DOCUMENT);intent.addCategory(Intent.CATEGORY_OPENABLE);intent.setType("*/*");
  intent.putExtra(Intent.EXTRA_ALLOW_MULTIPLE,true);
  try{activity.startActivityForResult(intent,PICK_FILES);}catch(ActivityNotFoundException e){message("ファイルを選べません","この端末にはファイル選択画面がありません。棋譜をコピーして貼り付けてください。");}
 }
 void onPicked(Intent data){
  if(data==null)return;ArrayList<Uri> uris=new ArrayList<>();
  if(data.getClipData()!=null)for(int i=0;i<data.getClipData().getItemCount();i++)uris.add(data.getClipData().getItemAt(i).getUri());
  else if(data.getData()!=null)uris.add(data.getData());
  importUris(uris);
 }
 /** Reads files (and ZIP archives) off the UI thread, then imports their text. */
 void importUris(List<Uri> uris){
  if(uris.isEmpty())return;busy=true;status="ファイルを読み込み中…";v.invalidate();
  ContentResolver resolver=activity.getContentResolver();
  io.execute(()->{
   ArrayList<String> texts=new ArrayList<>(),errors=new ArrayList<>();
   for(Uri uri:uris){
    try(InputStream in=resolver.openInputStream(uri)){
     if(in==null)throw new IOException("開けません");
     ByteArrayOutputStream out=new ByteArrayOutputStream();byte[] buffer=new byte[16384];int n;
     while((n=in.read(buffer))>0){out.write(buffer,0,n);if(out.size()>40_000_000)throw new IOException("ファイルが大きすぎます");}
     byte[] bytes=out.toByteArray();
     if(KifuParser.isZip(bytes))texts.addAll(KifuParser.unzip(bytes));else texts.add(KifuParser.decode(bytes));
    }catch(Exception e){errors.add(name(uri)+"："+e.getMessage());}
   }
   KifuLibrary.AddResult total=addAll(texts);
   v.post(()->finishImport(total,errors));
  });
 }
 void importTexts(List<String> texts,List<String> errors){
  busy=true;status="取り込み中…";v.invalidate();
  io.execute(()->{KifuLibrary.AddResult total=addAll(texts);v.post(()->finishImport(total,errors));});
 }
 /** Runs on the IO thread. */
 private KifuLibrary.AddResult addAll(List<String> texts){
  KifuLibrary.AddResult total=new KifuLibrary.AddResult();long now=System.currentTimeMillis();
  for(String text:texts){KifuLibrary.AddResult r=library.add(text,now);total.added+=r.added;total.duplicates+=r.duplicates;total.rejected+=r.rejected;total.entries.addAll(r.entries);}
  if(total.added>0)try{library.save();}catch(IOException e){android.util.Log.e("Shogi","Kifu save failed",e);}
  return total;
 }
 private void finishImport(KifuLibrary.AddResult r,List<String> errors){
  busy=false;status="";lastImport=r;importsCompleted++;recompute();v.invalidate();
  int mine=0;for(KifuLibrary.Entry e:r.entries){int s=KifuStats.side(e.game,accounts);if(s==KifuParser.BLACK||s==KifuParser.WHITE)mine++;}
  StringBuilder m=new StringBuilder();
  m.append("追加：").append(r.added).append("局\n");
  if(r.duplicates>0)m.append("取り込み済みのため除外：").append(r.duplicates).append("局\n");
  if(r.rejected>0)m.append("棋譜として読めなかった部分：").append(r.rejected).append("件\n");
  for(String e:errors)m.append(e).append('\n');
  if(r.added>0&&!accounts.isEmpty())m.append("\nうち自分の対局：").append(mine).append("局");
  if(r.added>0&&!accounts.isEmpty()&&mine<r.added)m.append("（").append(r.added-mine).append("局は自分の名前が見つかりません）");
  if(r.added==0&&r.duplicates==0)m.append("\nKIF・KI2・CSA形式の棋譜を貼り付けてください。");
  boolean ask=accounts.isEmpty()&&library.size()>0;
  if(ask)m.append("\n次に「自分の名前」で棋譜に載っている自分のアカウント名を選んでください。");
  AlertDialog.Builder b=new AlertDialog.Builder(activity).setTitle("棋譜の取り込み").setMessage(m.toString().trim());
  if(ask)b.setPositiveButton("自分の名前を選ぶ",(d,k)->accountDialog()).setNegativeButton("あとで",null);
  else b.setPositiveButton("OK",null);
  show(b.create());
 }
 private static String name(Uri uri){String s=uri.getLastPathSegment();return s==null?uri.toString():s;}
 void confirmClear(){
  show(new AlertDialog.Builder(activity).setTitle("すべて削除").setMessage("取り込んだ棋譜 "+library.size()+"局をすべて削除しますか？自分の名前の設定は残ります。")
   .setPositiveButton("削除",(d,k)->{library.clear();v.studyScroll=0;recompute();persist();v.invalidate();}).setNegativeButton("キャンセル",null).create());
 }

 // ------------------------------------------------------------------ settings dialogs

 void accountDialog(){
  if(!loaded)return;
  LinearLayout box=new LinearLayout(activity);box.setOrientation(LinearLayout.VERTICAL);int pad=dp(20);box.setPadding(pad,dp(6),pad,dp(4));
  TextView info=new TextView(activity);info.setTextSize(13);
  info.setText("棋譜の先手・後手欄に載っている自分のアカウント名を選んでください。複数サイトのアカウントを同時に選べます。段位・レーティングの表記、全角/半角、大文字/小文字は区別せずに照合します。");
  box.addView(info);
  List<Map.Entry<String,Integer>> candidates=KifuStats.candidateNames(library.entries());
  ArrayList<CheckBox> boxes=new ArrayList<>();ArrayList<String> names=new ArrayList<>();
  if(!candidates.isEmpty()){
   TextView head=new TextView(activity);head.setText("棋譜に登場する名前（多い順）");head.setTextSize(12);head.setPadding(0,dp(10),0,dp(2));box.addView(head);
  }
  for(int i=0;i<candidates.size()&&i<60;i++){
   Map.Entry<String,Integer> c=candidates.get(i);CheckBox cb=new CheckBox(activity);cb.setText(c.getKey()+"（"+c.getValue()+"局）");cb.setTextSize(15);
   for(String a:accounts)if(KifuParser.sameAccount(c.getKey(),a)){cb.setChecked(true);break;}
   boxes.add(cb);names.add(c.getKey());box.addView(cb);
  }
  ArrayList<String> others=new ArrayList<>();
  for(String a:accounts){boolean listedName=false;for(String n:names)if(KifuParser.sameAccount(n,a)){listedName=true;break;}if(!listedName)others.add(a);}
  EditText manual=new EditText(activity);manual.setHint("ほかの名前（カンマ・改行区切り）");manual.setText(String.join(", ",others));manual.setTextSize(14);
  manual.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_MULTI_LINE|InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
  TextView manualHead=new TextView(activity);manualHead.setText("一覧にない名前を直接入力");manualHead.setTextSize(12);manualHead.setPadding(0,dp(10),0,0);
  box.addView(manualHead);box.addView(manual);
  ScrollView scroll=new ScrollView(activity);scroll.addView(box);
  AlertDialog d=new AlertDialog.Builder(activity).setTitle("自分のアカウント名").setView(scroll)
   .setPositiveButton("保存",(x,k)->{
    ArrayList<String> chosen=new ArrayList<>();
    for(int i=0;i<boxes.size();i++)if(boxes.get(i).isChecked())chosen.add(names.get(i));
    for(String part:manual.getText().toString().split("[,，、\\n]")){String t=KifuParser.trim(part);if(!t.isEmpty()&&!chosen.contains(t))chosen.add(t);}
    setAccounts(chosen);
   }).setNegativeButton("キャンセル",null).create();
  accountBoxes=boxes;accountNames=names;accountManual=manual;
  show(d);
 }
 // Exposed to the instrumentation test.
 List<CheckBox> accountBoxes=Collections.emptyList();List<String> accountNames=Collections.emptyList();EditText accountManual;

 void setAccounts(List<String> chosen){
  accounts.clear();accounts.addAll(chosen);savePreferences();v.studyScroll=0;recompute();v.invalidate();
 }
 void filterDialog(){
  if(!loaded)return;
  LinkedHashMap<String,Integer> sites=new LinkedHashMap<>(),events=new LinkedHashMap<>();
  for(KifuLibrary.Entry e:KifuStats.newestFirst(library.entries())){sites.merge(e.game.service.isEmpty()?"サイト不明":e.game.service,1,Integer::sum);events.merge(e.game.group(),1,Integer::sum);}
  ArrayList<String> labels=new ArrayList<>(),values=new ArrayList<>();
  labels.add("すべての棋譜（"+library.size()+"局）");values.add("");
  for(Map.Entry<String,Integer> s:sites.entrySet()){labels.add("サイト："+s.getKey()+"（"+s.getValue()+"局）");values.add("site:"+s.getKey());}
  for(Map.Entry<String,Integer> s:events.entrySet()){labels.add("棋戦："+s.getKey()+"（"+s.getValue()+"局）");values.add("event:"+s.getKey());}
  int checked=Math.max(0,values.indexOf(filter));
  show(new AlertDialog.Builder(activity).setTitle("集計する棋譜").setSingleChoiceItems(labels.toArray(new String[0]),checked,(d,k)->{setFilter(values.get(k));d.dismiss();})
   .setNegativeButton("閉じる",null).create());
 }
 void setFilter(String value){filter=value==null?"":value;savePreferences();v.studyScroll=0;recompute();v.invalidate();}

 void detailDialog(KifuLibrary.Entry e,int side){
  KifuParser.Game g=e.game;StringBuilder m=new StringBuilder();
  if(!g.dateText.isEmpty())m.append("日時：").append(g.dateText).append('\n');
  if(!g.event.isEmpty())m.append("棋戦：").append(g.event).append('\n');
  if(!g.service.isEmpty())m.append("サイト：").append(g.service).append('\n');
  if(!g.site.isEmpty()&&!g.site.equals(g.service))m.append("場所：").append(g.site).append('\n');
  if(!g.timeControl.isEmpty())m.append("持ち時間：").append(g.timeControl).append('\n');
  m.append("手合割：").append(g.handicapName).append('\n');
  m.append(g.sideName(KifuParser.BLACK)).append("：").append(g.black.isEmpty()?"（記載なし）":g.black).append(side==KifuParser.BLACK||side==2?"（自分）":"").append('\n');
  m.append(g.sideName(KifuParser.WHITE)).append("：").append(g.white.isEmpty()?"（記載なし）":g.white).append(side==KifuParser.WHITE||side==2?"（自分）":"").append('\n');
  m.append("結果：").append(resultText(g)).append("・").append(g.moves).append("手\n");
  if(side==KifuParser.BLACK||side==KifuParser.WHITE)m.append("自分の結果：").append(myResult(g,side)).append('\n');
  else if(side==2)m.append("先手・後手とも自分の名前のため集計対象外です\n");
  else m.append(accounts.isEmpty()?"自分の名前が未設定です\n":"自分の名前が見つからないため集計対象外です\n");
  if(!g.opening.isEmpty())m.append("戦型：").append(g.opening).append('\n');
  m.append("形式：").append(g.format);
  show(new AlertDialog.Builder(activity).setTitle("棋譜の詳細").setMessage(m.toString())
   .setPositiveButton("閉じる",null).setNeutralButton("削除",(d,k)->confirmDelete(e)).create());
 }
 void confirmDelete(KifuLibrary.Entry e){
  show(new AlertDialog.Builder(activity).setMessage("この棋譜を削除しますか？").setPositiveButton("削除",(d,k)->{if(library.remove(e)){recompute();persist();v.invalidate();}})
   .setNegativeButton("キャンセル",null).create());
 }
 static String resultText(KifuParser.Game g){
  switch(g.outcome){
   case KifuParser.BLACK_WIN:return g.sideName(KifuParser.BLACK)+"の勝ち（"+g.reason+"）";
   case KifuParser.WHITE_WIN:return g.sideName(KifuParser.WHITE)+"の勝ち（"+g.reason+"）";
   case KifuParser.DRAW:return "引き分け（"+g.reason+"）";
   case KifuParser.ABORTED:return "中断";
   default:return "結果の記載なし";
  }
 }
 static String myResult(KifuParser.Game g,int side){
  if(g.outcome==KifuParser.DRAW)return "引き分け";
  int w=g.winnerSide();return w==0?"不明":w==side?"勝ち":"負け";
 }
 void message(String title,String text){show(new AlertDialog.Builder(activity).setTitle(title).setMessage(text).setPositiveButton("OK",null).create());}
 void show(AlertDialog d){
  activity.choiceDialog=d;d.setOnDismissListener(x->{if(activity.choiceDialog==d)activity.choiceDialog=null;v.invalidate();});d.show();
 }
 int dp(float n){return Math.round(n*activity.getResources().getDisplayMetrics().density);}

 // ------------------------------------------------------------------ touch

 /** x and screenY in view units; contentY includes the scroll offset. */
 void tap(float x,float screenY,float contentY){
  if(screenY<BAR){
   if(x<90)v.enterMode(MainActivity.HOME);else if(x<200)addMenu();else if(x<300)accountDialog();else filterDialog();
   return;
  }
  if(!loaded||busy)return;
  if(stats.imported==0){if(contentY>=yEmpty&&contentY<=yEmpty+EMPTY_H)addMenu();return;}
  if(contentY>=ySummary&&contentY<=ySummary+SUMMARY_H){if(accounts.isEmpty()||stats.mine.isEmpty())accountDialog();return;}
  if(!stats.mine.isEmpty()&&contentY>=yGroups+36&&contentY<yGroups+36+groupNames.size()*GROUP_ROW){
   int i=(int)((contentY-yGroups-36)/GROUP_ROW);if(i>=0&&i<groupNames.size())setFilter("event:"+groupNames.get(i));return;
  }
  if(contentY>=listTop&&!listed.isEmpty()){
   int i=(int)((contentY-listTop)/ROW);if(i>=0&&i<listed.size())detailDialog(listed.get(i),listedSide[i]);
  }
 }

 // ------------------------------------------------------------------ drawing

 void draw(Canvas c){
  float scroll=v.studyScroll;
  c.save();c.clipRect(0,BAR,400,v.H);c.translate(0,-scroll);
  if(!loaded)card(c,CONTENT_TOP,90,"棋譜を読み込み中…");
  else if(stats.imported==0)drawEmpty(c,yEmpty);
  else{
   drawSummary(c,ySummary);
   if(!stats.mine.isEmpty()){drawSides(c,ySides);drawMoves(c,yMoves);drawReasons(c,yReasons);drawTrend(c,yTrend);drawGroups(c,yGroups);}
   drawList(c,yList,scroll);
  }
  c.restore();
  v.darkPanel(c,new RectF(4,0,396,BAR));
  text(c,"モード",45,22,11,0xfff5e4c8,Paint.Align.CENTER,true);
  text(c,"棋譜を追加",145,22,10.5f,loaded&&!busy?Color.WHITE:INK2,Paint.Align.CENTER,true);
  text(c,"自分の名前",250,22,10.5f,Color.WHITE,Paint.Align.CENTER,true);
  text(c,filter.isEmpty()?"絞り込み":"絞り込み中",348,22,10.5f,filter.isEmpty()?Color.WHITE:HEAD,Paint.Align.CENTER,true);
  if(busy){
   v.paint.reset();v.paint.setColor(0xe0300909);c.drawRoundRect(75,v.H/2-32,325,v.H/2+32,12,12,v.paint);
   text(c,status,200,v.H/2+6,16,0xffffdd8b,Paint.Align.CENTER,true);
  }
 }
 private void card(Canvas c,float y,float h,String title){
  v.darkPanel(c,new RectF(L,y,R,y+h));
  if(title!=null)text(c,title,14,y+19,11.5f,HEAD,Paint.Align.LEFT,true);
 }
 private void drawEmpty(Canvas c,float y){
  card(c,y,EMPTY_H,"棋譜分析：自分の勝率・手数・先後をグラフ化");
  String[] lines={
   "1. 将棋ウォーズ・将棋倶楽部24・81道場・将棋クエスト・",
   "    lishogi などで棋譜をコピー（またはファイル保存）",
   "2. 上の「棋譜を追加」から貼り付け、またはファイル選択",
   "    （.kif .kifu .ki2 .csa .txt、ZIP、複数選択可）",
   "3. 「自分の名前」で棋譜に載っている自分の",
   "    アカウント名を選ぶと勝率などを集計します",
   "",
   "・複数局をまとめて貼り付けできます",
   "・同じ棋譜は自動で除外します",
   "・先手/後手名、日時、棋戦、手合割、手数、勝敗と",
   "  終局理由（投了・詰み・時間切れ等）を読み取ります"};
  for(int i=0;i<lines.length;i++)text(c,lines[i],16,y+44+i*16.5f,10,i<6?INK:INK2,Paint.Align.LEFT,false);
  if(loadError!=null)text(c,"保存データを読めませんでした："+loadError,16,y+EMPTY_H-8,8.5f,LOSS,Paint.Align.LEFT,false);
 }
 private void drawSummary(Canvas c,float y){
  card(c,y,SUMMARY_H,null);
  KifuStats s=stats;
  String who=accounts.isEmpty()?"自分の名前：未設定":"自分："+String.join("、",accounts);
  text(c,fit(who,10,372),14,y+17,10,accounts.isEmpty()?HEAD:INK,Paint.Align.LEFT,true);
  String scope=KifuStats.filterLabel(filter)+"・取込"+s.imported+"局"+(filter.isEmpty()?"":"（対象"+(s.imported-s.filteredOut)+"局）")+"・自分の対局"+s.mine.size()+"局";
  text(c,fit(scope,8.5f,372),14,y+32,8.5f,INK2,Paint.Align.LEFT,false);
  if(accounts.isEmpty()||s.mine.isEmpty()){
   text(c,accounts.isEmpty()?"自分のアカウント名を選んでください":"選んだ名前の対局が見つかりません",200,y+66,14,Color.WHITE,Paint.Align.CENTER,true);
   text(c,"ここをタップ、または上の「自分の名前」から設定",200,y+88,9.5f,INK2,Paint.Align.CENTER,false);
   if(!accounts.isEmpty()&&(s.unmatched>0||s.bothMatched>0))text(c,"名前が一致しない棋譜 "+s.unmatched+"局"+(s.bothMatched>0?"・先後とも一致 "+s.bothMatched+"局":""),200,y+106,8.5f,INK2,Paint.Align.CENTER,false);
   return;
  }
  text(c,"勝率",14,y+52,10,INK2,Paint.Align.LEFT,false);
  text(c,KifuStats.percent(s.all.rate()),12,y+86,32,Color.WHITE,Paint.Align.LEFT,true);
  swatch(c,206,y+48,WIN);text(c,s.all.wins+"勝",216,y+55,16,Color.WHITE,Paint.Align.LEFT,true);
  swatch(c,282,y+48,LOSS);text(c,s.all.losses+"敗",292,y+55,16,Color.WHITE,Paint.Align.LEFT,true);
  text(c,"引分 "+s.all.draws+"・中断/結果なし "+s.all.other,206,y+73,8.5f,INK2,Paint.Align.LEFT,false);
  if(s.unmatched>0||s.bothMatched>0)text(c,"名前不一致 "+s.unmatched+"局"+(s.bothMatched>0?"・先後とも一致 "+s.bothMatched+"局":"")+"は対象外",206,y+86,8,INK2,Paint.Align.LEFT,false);
  float x0=14,x1=386,top=y+96,bottom=y+104;int total=s.all.wins+s.all.losses+s.all.draws+s.all.other;
  if(total==0)roundBar(c,x0,top,x1,bottom,TRACK);
  else{
   // Thin segmented bar: wins | losses | draws and others, 1-unit surface gap between parts.
   int[] parts={s.all.wins,s.all.losses,s.all.draws+s.all.other};int[] colors={WIN,LOSS,NEUTRAL};
   int segments=0;for(int part:parts)if(part>0)segments++;
   float gap=1,usable=(x1-x0)-gap*(segments-1),x=x0;
   for(int i=0;i<3;i++){if(parts[i]==0)continue;float w=usable*parts[i]/total;roundBar(c,x,top,x+w,bottom,colors[i]);x+=w+gap;}
  }
  text(c,"勝率＝勝ち÷(勝ち＋負け)。引分・中断・結果の記載がない棋譜は除外",14,y+118,7.5f,INK2,Paint.Align.LEFT,false);
 }
 private void drawSides(Canvas c,float y){
  card(c,y,36+sideRows*26,"先手・後手別の勝率");
  text(c,"線＝50%",386,y+19,7.5f,INK2,Paint.Align.RIGHT,false);
  float row=y+40;
  meterRow(c,row,"▲ 先手",stats.sente);row+=26;meterRow(c,row,"△ 後手",stats.gote);row+=26;
  if(stats.shitate.games()>0){meterRow(c,row,"駒落ち 下手",stats.shitate);row+=26;}
  if(stats.uwate.games()>0)meterRow(c,row,"駒落ち 上手",stats.uwate);
 }
 private void meterRow(Canvas c,float y,String label,KifuStats.Tally t){
  text(c,label,14,y+9,11,Color.WHITE,Paint.Align.LEFT,true);
  float x0=92,x1=262;roundBar(c,x0,y+1,x1,y+11,TRACK);
  double rate=t.rate();if(!Double.isNaN(rate)&&rate>0)roundBar(c,x0,y+1,x0+(float)((x1-x0)*rate),y+11,WIN);
  v.paint.reset();v.paint.setColor(0xffe9e2d6);v.paint.setStrokeWidth(.8f);float mid=(x0+x1)/2;c.drawLine(mid,y-1,mid,y+13,v.paint);
  text(c,KifuStats.percent(rate),270,y+10,11.5f,Color.WHITE,Paint.Align.LEFT,true);
  text(c,t.games()==0?"対局なし":t.wins+"勝"+t.losses+"敗"+(t.draws+t.other>0?"他"+(t.draws+t.other):""),386,y+10,8.5f,INK2,Paint.Align.RIGHT,false);
 }
 private void drawMoves(Canvas c,float y){
  card(c,y,MOVES_H,"何手で負けたか・勝ったか（総手数）");
  legend(c,y+19);
  RectF chart=new RectF(36,y+38,386,y+148);plot(c,chart);
  int max=1;for(int i=0;i<KifuStats.BUCKETS.length;i++)max=Math.max(max,Math.max(stats.winBuckets[i],stats.lossBuckets[i]));
  int top=niceMax(max);
  gridY(c,chart,top,"");
  float group=chart.width()/KifuStats.BUCKETS.length,bw=Math.min(15,group/2-3);
  for(int i=0;i<KifuStats.BUCKETS.length;i++){
   float cx=chart.left+group*(i+.5f);
   column(c,cx-bw-1,cx-1,chart,stats.winBuckets[i],top,WIN);
   column(c,cx+1,cx+bw+1,chart,stats.lossBuckets[i],top,LOSS);
   text(c,KifuStats.BUCKETS[i],cx,chart.bottom+11,7,INK2,Paint.Align.CENTER,false);
  }
  text(c,"手",chart.right,chart.bottom+21,7,INK2,Paint.Align.RIGHT,false);
  KifuStats.MoveSummary l=stats.lossMoves,w=stats.winMoves;
  text(c,"負け "+l.count+"局："+(l.count==0?"―":"平均"+one(l.average)+"手・中央値"+one(l.median)+"手・最短"+l.min+"手"),14,y+182,9,Color.WHITE,Paint.Align.LEFT,false);
  text(c,"勝ち "+w.count+"局："+(w.count==0?"―":"平均"+one(w.average)+"手・中央値"+one(w.median)+"手・最長"+w.max+"手"),14,y+198,9,Color.WHITE,Paint.Align.LEFT,false);
 }
 private void column(Canvas c,float x0,float x1,RectF chart,int count,int top,int color){
  if(count<=0)return;float h=chart.height()*count/top,y0=chart.bottom-h;
  v.paint.reset();v.paint.setAntiAlias(true);v.paint.setColor(color);
  c.drawRoundRect(new RectF(x0,y0,x1,chart.bottom),1.6f,1.6f,v.paint);c.drawRect(x0,Math.max(y0,chart.bottom-1.6f),x1,chart.bottom,v.paint);
  text(c,""+count,(x0+x1)/2,y0-2.5f,7,INK,Paint.Align.CENTER,false);
 }
 private void drawReasons(Canvas c,float y){
  card(c,y,44+reasonRows*20,"終局の内訳");
  text(c,"負けた理由",14,y+36,9.5f,INK,Paint.Align.LEFT,true);swatch(c,72,y+29,LOSS);
  text(c,"勝った理由",206,y+36,9.5f,INK,Paint.Align.LEFT,true);swatch(c,264,y+29,WIN);
  reasonColumn(c,14,y+44,stats.lossReasons,LOSS);reasonColumn(c,206,y+44,stats.winReasons,WIN);
 }
 private void reasonColumn(Canvas c,float x,float y,LinkedHashMap<String,Integer> reasons,int color){
  if(reasons.isEmpty()){text(c,"なし",x,y+12,9,INK2,Paint.Align.LEFT,false);return;}
  ArrayList<Map.Entry<String,Integer>> rows=new ArrayList<>(reasons.entrySet());
  int max=rows.get(0).getValue(),shown=Math.min(MAX_REASONS,rows.size());int rest=0;
  for(int i=MAX_REASONS-1;i<rows.size()&&rows.size()>MAX_REASONS;i++)rest+=rows.get(i).getValue();
  for(int i=0;i<shown;i++){
   boolean folded=rows.size()>MAX_REASONS&&i==MAX_REASONS-1;String label=folded?"その他":rows.get(i).getKey();int n=folded?rest:rows.get(i).getValue();
   float row=y+i*20;text(c,fit(label,9.5f,52),x,row+11,9.5f,Color.WHITE,Paint.Align.LEFT,false);
   float b0=x+56,b1=x+150;roundBar(c,b0,row+3,b0+Math.max(2,(b1-b0)*n/(float)Math.max(max,1)),row+11,color);
   text(c,""+n,x+178,row+11,9.5f,INK,Paint.Align.RIGHT,false);
  }
 }
 private void drawTrend(Canvas c,float y){
  card(c,y,TREND_H,"勝率の推移（古い順）");
  int n=stats.rolling.length;
  float lx=200;v.paint.reset();v.paint.setAntiAlias(true);v.paint.setColor(WIN);v.paint.setStrokeWidth(1.8f);c.drawLine(lx,y+16,lx+14,y+16,v.paint);
  text(c,"直近"+KifuStats.ROLLING+"局",lx+17,y+19,8.5f,INK,Paint.Align.LEFT,false);
  v.paint.setColor(NEUTRAL);v.paint.setStrokeWidth(1.4f);v.paint.setPathEffect(new DashPathEffect(new float[]{3,2},0));c.drawLine(lx+72,y+16,lx+86,y+16,v.paint);v.paint.setPathEffect(null);
  text(c,"通算",lx+89,y+19,8.5f,INK,Paint.Align.LEFT,false);
  text(c,n+"局",386,y+19,8.5f,INK2,Paint.Align.RIGHT,false);
  RectF chart=new RectF(36,y+32,380,y+142);plot(c,chart);
  for(int p:new int[]{0,50,100}){
   float py=chart.bottom-chart.height()*p/100f;v.paint.reset();v.paint.setColor(p==50?0xffa9b3bd:PLOT_GRID);v.paint.setStrokeWidth(.6f);
   if(p==50)v.paint.setPathEffect(new DashPathEffect(new float[]{2,2},0));c.drawLine(chart.left,py,chart.right,py,v.paint);v.paint.setPathEffect(null);
   text(c,p+"%",chart.left-3,py+3,7,INK2,Paint.Align.RIGHT,false);
  }
  if(n<2){text(c,"勝ち・負けが2局以上になると表示します",chart.centerX(),chart.centerY()+3,9,INK2,Paint.Align.CENTER,false);return;}
  c.save();c.clipRect(chart.left-2,chart.top-2,chart.right+2,chart.bottom+2);
  line(c,chart,stats.cumulative,NEUTRAL,1.4f,true);line(c,chart,stats.rolling,WIN,1.8f,false);
  c.restore();
  float lastX=chart.right,lastY=chart.bottom-chart.height()*(float)stats.rolling[n-1];
  v.paint.reset();v.paint.setAntiAlias(true);v.paint.setColor(PLOT);c.drawCircle(lastX,lastY,3.4f,v.paint);v.paint.setColor(WIN);c.drawCircle(lastX,lastY,2.4f,v.paint);
  text(c,Math.round(stats.rolling[n-1]*100)+"%",Math.min(lastX,392),lastY<chart.top+12?lastY+12:lastY-6,8,INK,Paint.Align.RIGHT,true);
  text(c,"1局目"+(stats.firstDate.isEmpty()?"":" "+dateOnly(stats.firstDate)),chart.left,chart.bottom+12,7.5f,INK2,Paint.Align.LEFT,false);
  text(c,n+"局目"+(stats.lastDate.isEmpty()?"":" "+dateOnly(stats.lastDate)),chart.right,chart.bottom+12,7.5f,INK2,Paint.Align.RIGHT,false);
  text(c,"引分・中断・結果なしを除く。日時のない棋譜は取り込み順",chart.left,chart.bottom+27,7.5f,INK2,Paint.Align.LEFT,false);
 }
 private void line(Canvas c,RectF chart,double[] values,int color,float width,boolean dashed){
  Path path=new Path();int n=values.length;
  for(int i=0;i<n;i++){float x=chart.left+chart.width()*i/(n-1),y=chart.bottom-chart.height()*(float)values[i];if(i==0)path.moveTo(x,y);else path.lineTo(x,y);}
  v.paint.reset();v.paint.setAntiAlias(true);v.paint.setStyle(Paint.Style.STROKE);v.paint.setStrokeJoin(Paint.Join.ROUND);v.paint.setStrokeCap(Paint.Cap.ROUND);v.paint.setColor(color);v.paint.setStrokeWidth(width);
  if(dashed)v.paint.setPathEffect(new DashPathEffect(new float[]{3,2},0));c.drawPath(path,v.paint);v.paint.setPathEffect(null);v.paint.setStyle(Paint.Style.FILL);
 }
 private void drawGroups(Canvas c,float y){
  float h=40+groupNames.size()*GROUP_ROW+(stats.groups.size()>MAX_GROUPS?14:0);
  card(c,y,h,"棋戦・サイト別");text(c,"タップで絞り込み",386,y+19,7.5f,INK2,Paint.Align.RIGHT,false);
  for(int i=0;i<groupNames.size();i++){
   KifuStats.Tally t=stats.groups.get(groupNames.get(i));float row=y+38+i*GROUP_ROW;
   text(c,fit(groupNames.get(i),9.5f,150),14,row+10,9.5f,Color.WHITE,Paint.Align.LEFT,false);
   float x0=170,x1=262;roundBar(c,x0,row+2,x1,row+10,TRACK);double rate=t.rate();
   if(!Double.isNaN(rate)&&rate>0)roundBar(c,x0,row+2,x0+(float)((x1-x0)*rate),row+10,WIN);
   text(c,KifuStats.percent(rate),268,row+10,9.5f,Color.WHITE,Paint.Align.LEFT,true);
   text(c,t.wins+"勝"+t.losses+"敗",386,row+10,8.5f,INK2,Paint.Align.RIGHT,false);
  }
  if(stats.groups.size()>MAX_GROUPS)text(c,"ほか"+(stats.groups.size()-MAX_GROUPS)+"件は「絞り込み」から選べます",14,y+h-6,8,INK2,Paint.Align.LEFT,false);
 }
 private void drawList(Canvas c,float y,float scroll){
  float h=38+Math.max(1,listed.size())*ROW+12;card(c,y,h,"棋譜一覧（新しい順）");
  text(c,"タップで詳細・削除",386,y+19,7.5f,INK2,Paint.Align.RIGHT,false);
  if(listed.isEmpty()){text(c,"この条件の棋譜はありません",200,listTop+18,9.5f,INK2,Paint.Align.CENTER,false);return;}
  int first=Math.max(0,(int)((scroll-listTop)/ROW)-1),last=Math.min(listed.size()-1,(int)((scroll+v.H-listTop)/ROW)+1);
  for(int i=first;i<=last;i++){
   KifuLibrary.Entry e=listed.get(i);KifuParser.Game g=e.game;int side=listedSide[i];float row=listTop+i*ROW;
   v.paint.reset();v.paint.setColor(0xff5a4c3d);v.paint.setStrokeWidth(.5f);c.drawLine(14,row,386,row,v.paint);
   String badge;int color;
   if(side==KifuParser.BLACK||side==KifuParser.WHITE){
    String r=myResult(g,side);badge=r.equals("勝ち")?"勝":r.equals("負け")?"負":r.equals("引き分け")?"分":"？";color=badge.equals("勝")?WIN:badge.equals("負")?LOSS:NEUTRAL;
   }else{badge="―";color=0xff3a3d40;}
   v.paint.reset();v.paint.setAntiAlias(true);v.paint.setColor(color);c.drawRoundRect(new RectF(14,row+6,34,row+26),3,3,v.paint);
   text(c,badge,24,row+20,11,Color.WHITE,Paint.Align.CENTER,true);
   String head=(g.dateText.isEmpty()?"日時なし":g.dateText)+"  "+(g.event.isEmpty()?g.service:g.event);
   text(c,fit(head,8,250),40,row+12,8,INK2,Paint.Align.LEFT,false);
   String players;
   if(side==KifuParser.BLACK||side==KifuParser.WHITE)players=(side==KifuParser.BLACK?"▲":"△")+g.sideName(side)+"  vs "+opponentName(g.player(-side));
   else players="▲"+opponentName(g.black)+"  △"+opponentName(g.white);
   text(c,fit(players,10,250),40,row+25,10,Color.WHITE,Paint.Align.LEFT,true);
   text(c,g.moves+"手",386,row+13,9,Color.WHITE,Paint.Align.RIGHT,true);
   text(c,fit(g.outcome==KifuParser.UNKNOWN?"結果なし":g.reason,8,90),386,row+25,8,INK2,Paint.Align.RIGHT,false);
  }
 }
 private static String opponentName(String s){return s==null||s.isEmpty()?"（名前なし）":s;}

 // ------------------------------------------------------------------ small drawing helpers

 private void plot(Canvas c,RectF r){v.paint.reset();v.paint.setColor(PLOT);c.drawRect(r,v.paint);}
 private void gridY(Canvas c,RectF chart,int top,String unit){
  for(int i=0;i<=4;i++){
   float py=chart.bottom-chart.height()*i/4;v.paint.reset();v.paint.setColor(i==0?0xffa9b3bd:PLOT_GRID);v.paint.setStrokeWidth(i==0?.8f:.5f);c.drawLine(chart.left,py,chart.right,py,v.paint);
   if(i%2==0&&top*i%4==0)text(c,(top*i/4)+unit,chart.left-3,py+3,7,INK2,Paint.Align.RIGHT,false);
  }
 }
 private void legend(Canvas c,float baseline){
  swatch(c,300,baseline-7,WIN);text(c,"勝ち",310,baseline,8.5f,INK,Paint.Align.LEFT,false);
  swatch(c,346,baseline-7,LOSS);text(c,"負け",356,baseline,8.5f,INK,Paint.Align.LEFT,false);
 }
 private void swatch(Canvas c,float x,float y,int color){v.paint.reset();v.paint.setAntiAlias(true);v.paint.setColor(color);c.drawRoundRect(new RectF(x,y,x+7,y+7),1.2f,1.2f,v.paint);}
 private void roundBar(Canvas c,float x0,float y0,float x1,float y1,int color){
  if(x1<=x0)return;v.paint.reset();v.paint.setAntiAlias(true);v.paint.setColor(color);float r=Math.min(1.6f,(x1-x0)/2);c.drawRoundRect(new RectF(x0,y0,x1,y1),r,r,v.paint);
 }
 static int niceMax(int max){int[] steps={1,2,4,8,12,16,20,40,60,80,100,200,400,600,800,1000};for(int s:steps)if(s>=max)return s;return ((max+399)/400)*400;}
 private static String one(double x){return Math.abs(x-Math.rint(x))<1e-9?String.valueOf((long)Math.rint(x)):String.format(Locale.US,"%.1f",x);}
 private static String dateOnly(String s){int i=s.indexOf(' ');return i<0?s:s.substring(0,i);}
 void text(Canvas c,String s,float x,float y,float size,int color,Paint.Align align,boolean bold){
  Paint p=v.paint;p.reset();p.setAntiAlias(true);p.setTextSize(size);p.setColor(color);p.setTypeface(Typeface.create("sans-serif",bold?Typeface.BOLD:Typeface.NORMAL));
  p.setTextAlign(align);p.setShadowLayer(1.2f,0,.6f,0xff1d0703);c.drawText(s,x,y,p);
 }
 String fit(String s,float size,float width){
  Paint p=v.paint;p.reset();p.setTextSize(size);p.setTypeface(Typeface.create("sans-serif",Typeface.BOLD));
  if(p.measureText(s)<=width)return s;
  int n=s.length();while(n>1&&p.measureText(s.substring(0,n)+"…")>width)n--;return s.substring(0,n)+"…";
 }
}
