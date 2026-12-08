package com.presentsoft.shogi3minutes;

import android.app.*;
import android.content.*;
import android.os.*;
import android.text.InputType;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.util.*;
import java.util.concurrent.*;

/**
 * 成績分析: the copied records of the archive analysed by the player names written in them. The user
 * picks their account names (several services at once); the page draws win rate, sente/gote, the number
 * of moves of losses and wins, how games ended, the trend and per-event results, and lists the records.
 * A record can be opened in the study mode through the archive page.
 */
public final class RecordAnalysisActivity extends Activity implements AnalysisView.Listener {
 static final String PREFS="record_analysis";
 final ExecutorService io=Executors.newSingleThreadExecutor();
 final ArrayList<String> accounts=new ArrayList<>();
 String filter="";
 List<KifuStats.Entry> entries=Collections.emptyList();int withoutText;boolean loaded;
 KifuStats stats;
 AnalysisView chart;ScrollView scroll;TextView status;Button accountsButton,filterButton;
 // Exposed to the instrumentation test.
 AlertDialog dialog;List<CheckBox> accountBoxes=Collections.emptyList();List<String> accountNames=Collections.emptyList();EditText accountManual;

 int dp(float n){return Math.round(n*getResources().getDisplayMetrics().density);}
 TextView text(String value,int size,int color){TextView t=new TextView(this);t.setText(value);t.setTextSize(size);t.setTextColor(color);t.setTypeface(Fonts.medium);return t;}
 Button button(String label,View.OnClickListener click){Button b=new Button(this);b.setText(label);b.setAllCaps(false);b.setOnClickListener(click);return b;}

 @Override public void onCreate(Bundle state){
  super.onCreate(state);Fonts.load(getAssets());getWindow().setStatusBarColor(0xff400b0c);getWindow().setNavigationBarColor(0xff400b0c);
  SharedPreferences p=getSharedPreferences(PREFS,MODE_PRIVATE);
  for(String a:p.getString("accounts","").split("\n"))if(!a.trim().isEmpty())accounts.add(a.trim());
  filter=p.getString("filter","");
  LinearLayout root=new LinearLayout(this);root.setOrientation(LinearLayout.VERTICAL);root.setPadding(dp(12),dp(12),dp(12),0);root.setBackgroundColor(0xff400e12);
  LinearLayout bar=new LinearLayout(this);bar.setOrientation(LinearLayout.HORIZONTAL);
  bar.addView(button("戻る",v->finish()),new LinearLayout.LayoutParams(0,dp(48),1));
  accountsButton=button("自分の名前",v->accountDialog());bar.addView(accountsButton,new LinearLayout.LayoutParams(0,dp(48),1.4f));
  filterButton=button("絞り込み",v->filterDialog());bar.addView(filterButton,new LinearLayout.LayoutParams(0,dp(48),1.4f));
  root.addView(bar);
  TextView title=text("成績分析",26,0xffffe3ae);title.setTypeface(Fonts.bold);title.setPadding(dp(4),dp(14),0,dp(2));root.addView(title);
  status=text("棋譜を読み込み中…",15,0xffefddd0);status.setPadding(dp(4),0,0,dp(8));root.addView(status);
  chart=new AnalysisView(this,this);chart.showMessage("棋譜を読み込み中…");
  scroll=new ScrollView(this);scroll.setFillViewport(true);scroll.addView(chart,new FrameLayout.LayoutParams(-1,-2));
  root.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
  SafeWindow.setContent(this,root);
  boolean first=state==null;
  io.execute(()->{
   List<KifuStats.Entry> read=Collections.emptyList();int[] skipped=new int[1];String error=null;
   try{read=KifuStats.entries(new RecordStore(new File(getFilesDir(),"records")).list(),skipped);}catch(IOException|RuntimeException e){error=e.getMessage();}
   List<KifuStats.Entry> result=read;String failure=error;
   runOnUiThread(()->{if(isDestroyed())return;loaded(result,skipped[0],failure,first);});
  });
 }
 /** Leaving the app from this page counts as backgrounding, as on the archive page (coffee launch count). */
 @Override protected void onStop(){super.onStop();if(!isFinishing()&&!isChangingConfigurations())CoffeeBilling.get(this).backgrounded=true;}
 @Override protected void onDestroy(){io.shutdownNow();if(dialog!=null)dialog.dismiss();super.onDestroy();}

 void loaded(List<KifuStats.Entry> read,int skipped,String error,boolean first){
  if(error!=null){status.setText("棋譜を読み込めません："+error);chart.showMessage("過去の棋譜を読み込めませんでした");return;}
  entries=read;withoutText=skipped;loaded=true;recompute();
  if(first&&accounts.isEmpty()&&!entries.isEmpty())accountDialog();
 }
 void recompute(){
  if(!loaded)return;
  stats=KifuStats.compute(entries,accounts,filter);chart.show(stats,new ArrayList<>(accounts),withoutText);
  status.setText(stats.records==0?"コピーした棋譜がまだありません":"コピーした棋譜 "+stats.records+"局から集計（アプリ内の対局は含みません）");
  filterButton.setText(filter.isEmpty()?"絞り込み":"絞り込み中");
 }
 void save(){getSharedPreferences(PREFS,MODE_PRIVATE).edit().putString("accounts",String.join("\n",accounts)).putString("filter",filter).apply();}
 void setAccounts(List<String> chosen){accounts.clear();accounts.addAll(chosen);save();recompute();scroll.scrollTo(0,0);}
 void setFilter(String value){filter=value==null?"":value;save();recompute();scroll.scrollTo(0,0);}
 void show(AlertDialog d){dialog=d;d.setOnDismissListener(x->{if(dialog==d)dialog=null;});d.show();}

 // ------------------------------------------------------------------ AnalysisView.Listener

 @Override public void accounts(){accountDialog();}
 @Override public void filter(String value){setFilter(value);}
 @Override public void game(KifuStats.Entry e,int side){
  KifuParser.Game g=e.game;StringBuilder m=new StringBuilder();
  if(!g.dateText.isEmpty())m.append("日時：").append(g.dateText).append('\n');
  if(!g.event.isEmpty())m.append("棋戦：").append(g.event).append('\n');
  if(!g.service.isEmpty())m.append("サイト：").append(g.service).append('\n');
  if(!g.timeControl.isEmpty())m.append("持ち時間：").append(g.timeControl).append('\n');
  boolean mine=side==KifuParser.BLACK||side==KifuParser.WHITE;
  m.append("先手：").append(g.black.isEmpty()?"（記載なし）":g.black).append(side==KifuParser.BLACK||side==2?"（自分）":"").append('\n');
  m.append("後手：").append(g.white.isEmpty()?"（記載なし）":g.white).append(side==KifuParser.WHITE||side==2?"（自分）":"").append('\n');
  m.append("結果：").append(resultText(g)).append("・").append(g.moves).append("手\n");
  if(mine)m.append("自分の結果：").append(KifuStats.resultWord(new KifuStats.Mine(e,side).result));
  else if(side==2)m.append("先手・後手とも自分の名前のため集計していません");
  else m.append(accounts.isEmpty()?"自分の名前が未設定です":"自分の名前がないため集計していません");
  m.append("\n戦型（指し手から判定）：").append(e.opening==null?"判定なし（平手で20手以上の棋譜のみ）":e.opening.describe());
  if(!g.opening.isEmpty())m.append("\n戦型（棋譜に記載）：").append(g.opening);
  show(new AlertDialog.Builder(this).setTitle("棋譜の詳細").setMessage(m.toString())
   .setPositiveButton("検討で開く",(d,k)->{setResult(RESULT_OK,new Intent().putExtra("record_id",e.id));finish();})
   .setNegativeButton("閉じる",null).create());
 }
 static String resultText(KifuParser.Game g){
  switch(g.outcome){
   case KifuParser.BLACK_WIN:return "先手の勝ち（"+g.reason+"）";
   case KifuParser.WHITE_WIN:return "後手の勝ち（"+g.reason+"）";
   case KifuParser.DRAW:return "引き分け（"+g.reason+"）";
   case KifuParser.ABORTED:return "中断";
   default:return "結果の記載なし";
  }
 }

 // ------------------------------------------------------------------ dialogs

 void accountDialog(){
  if(!loaded)return;
  LinearLayout box=new LinearLayout(this);box.setOrientation(LinearLayout.VERTICAL);box.setPadding(dp(20),dp(6),dp(20),dp(4));
  TextView info=new TextView(this);info.setTextSize(15);
  info.setText("棋譜の先手・後手欄に載っている自分のアカウント名を選んでください。複数サイトのアカウントを同時に選べます。段位・レーティングの表記、全角/半角、大文字/小文字は区別せずに照合します。");
  box.addView(info);
  List<Map.Entry<String,Integer>> candidates=KifuStats.candidateNames(entries);
  ArrayList<CheckBox> boxes=new ArrayList<>();ArrayList<String> names=new ArrayList<>();
  if(!candidates.isEmpty()){TextView head=new TextView(this);head.setText("棋譜に載っている名前（多い順）");head.setTextSize(14);head.setPadding(0,dp(10),0,dp(2));box.addView(head);}
  for(int i=0;i<candidates.size()&&i<60;i++){
   Map.Entry<String,Integer> c=candidates.get(i);CheckBox cb=new CheckBox(this);cb.setText(c.getKey()+"（"+c.getValue()+"局）");cb.setTextSize(17);
   for(String a:accounts)if(KifuParser.sameAccount(c.getKey(),a)){cb.setChecked(true);break;}
   boxes.add(cb);names.add(c.getKey());box.addView(cb);
  }
  ArrayList<String> others=new ArrayList<>();
  for(String a:accounts){boolean listed=false;for(String n:names)if(KifuParser.sameAccount(n,a)){listed=true;break;}if(!listed)others.add(a);}
  TextView manualHead=new TextView(this);manualHead.setText("一覧にない名前を直接入力");manualHead.setTextSize(14);manualHead.setPadding(0,dp(10),0,0);box.addView(manualHead);
  EditText manual=new EditText(this);manual.setHint("ほかの名前（カンマ・改行区切り）");manual.setText(String.join(", ",others));manual.setTextSize(16);
  manual.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_MULTI_LINE|InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);box.addView(manual);
  ScrollView frame=new ScrollView(this);frame.addView(box);
  accountBoxes=boxes;accountNames=names;accountManual=manual;
  show(new AlertDialog.Builder(this).setTitle("自分のアカウント名").setView(frame)
   .setPositiveButton("保存",(x,k)->{
    ArrayList<String> chosen=new ArrayList<>();
    for(int i=0;i<boxes.size();i++)if(boxes.get(i).isChecked())chosen.add(names.get(i));
    for(String part:manual.getText().toString().split("[,，、\\n]")){String t=part.trim();if(!t.isEmpty()&&!chosen.contains(t))chosen.add(t);}
    setAccounts(chosen);
   }).setNegativeButton("キャンセル",null).create());
 }
 static void styleChoices(List<String> labels,List<String> values,String head,String prefix,String[] names,KifuStats.Tally[] t){
  for(int k=0;k<names.length;k++)if(t[k].games()>0){labels.add(head+names[k]+"（"+t[k].games()+"局）");values.add(prefix+names[k]);}
 }
 void filterDialog(){
  if(!loaded)return;
  LinkedHashMap<String,Integer> sites=new LinkedHashMap<>(),events=new LinkedHashMap<>();
  for(KifuStats.Entry e:KifuStats.unique(entries,null)){sites.merge(KifuStats.siteOf(e.game),1,Integer::sum);events.merge(e.game.group(),1,Integer::sum);}
  ArrayList<String> labels=new ArrayList<>(),values=new ArrayList<>();
  labels.add("すべての棋譜");values.add("");
  for(Map.Entry<String,Integer> s:sites.entrySet()){labels.add("サイト："+s.getKey()+"（"+s.getValue()+"局）");values.add("site:"+s.getKey());}
  for(Map.Entry<String,Integer> s:events.entrySet()){labels.add("棋戦："+s.getKey()+"（"+s.getValue()+"局）");values.add("event:"+s.getKey());}
  // 戦型 judged from the moves: only the user's games, so only when the names are set.
  KifuStats base=KifuStats.compute(entries,accounts,"");
  styleChoices(labels,values,"対局の形：","form:",KifuStats.FORMS,base.forms);
  styleChoices(labels,values,"自分の戦法：","style:",KifuOpening.STYLES,base.myStyles);
  styleChoices(labels,values,"相手の戦法：","versus:",KifuOpening.STYLES,base.opponentStyles);
  styleChoices(labels,values,"相居飛車：","kind:",KifuOpening.KINDS,base.kinds);
  int checked=Math.max(0,values.indexOf(filter));
  show(new AlertDialog.Builder(this).setTitle("集計する棋譜").setSingleChoiceItems(labels.toArray(new String[0]),checked,(d,k)->{setFilter(values.get(k));d.dismiss();})
   .setNegativeButton("閉じる",null).create());
 }
}
