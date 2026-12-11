package com.xlm.launcher;
import android.app.*;
import android.appwidget.*;
import android.media.*;
import android.content.ClipboardManager;
import android.content.*;
import android.content.pm.*;
import android.graphics.*;
import android.graphics.drawable.*;
import android.net.Uri;
import android.os.*;
import android.provider.*;
import android.text.*;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.net.*;
import java.util.*;

public class MainActivity extends Activity{
 PackageManager pm; Handler handler=new Handler(Looper.getMainLooper());
 TextView clockTv,dateTv,weatherTv,weatherIconTv,weatherSubTv,calTv;
 LinearLayout homeView,drawerView,gridBox,editBar; FrameLayout rootView; BgView bgView; GridLayout drawerGrid; ScrollView drawerScroll; EditText searchEt;
 boolean editMode=false,addMode=false; int addTargetFolder=-1,expandedFolder=-1,currentPage=0;
 List<Page> pages=new ArrayList<>(); LinearLayout foldersBox,widgetBox; TextView pageDots;
 AppWidgetHost widgetHost; AppWidgetManager widgetMgr; int pendingWidgetId=-1;
 float downX; int dragEdgeDir=0; boolean dragSwitchPending=false;
 HorizontalScrollView editScroll; long lastTapT=0; float lastTapX,lastTapY;
 Map<String,AppItem> appCache=new HashMap<>();
 List<String> undoStack=new ArrayList<>(); String lastSaved=null; boolean undoing=false;
 List<AppItem> allApps=new ArrayList<>(), shownApps=new ArrayList<>();
 long lastWeather=0; float downY; long downT;

 static class AppItem{String label,pkg;Drawable icon;Intent intent;long installTime=0;}
 static class WidgetItem{int id,w=320,h=140;WidgetItem(int i){id=i;}}
 static class Page{List<String> apps=new ArrayList<>();List<Folder> folders=new ArrayList<>();List<WidgetItem> widgets=new ArrayList<>();}
 static class Folder{String name;List<String> pkgs=new ArrayList<>();Folder(String n){name=n;}}
 static class Entry{String label,pkg,action;Entry(String l,String p,String a){label=l;pkg=p;action=a;}}

 int dp(int v){return (int)(v*getResources().getDisplayMetrics().density+0.5f);}
 GradientDrawable cardBg(int color,float r){GradientDrawable g=new GradientDrawable();g.setColor(color);g.setCornerRadius(dp((int)r));return g;}

 List<String> curApps(){return pages.get(currentPage).apps;}
 List<Folder> curFolders(){return pages.get(currentPage).folders;}
 List<WidgetItem> curWidgets(){return pages.get(currentPage).widgets;}
 @Override protected void onCreate(Bundle b){
  super.onCreate(b); pm=getPackageManager();
  widgetMgr=AppWidgetManager.getInstance(this);widgetHost=new AppWidgetHost(this,1024);
  getWindow().setFlags(WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS);
  getWindow().setBackgroundDrawable(new ColorDrawable(0x00000000));
  FrameLayout root=new FrameLayout(this);rootView=root;
  bgView=new BgView(this);
  root.addView(bgView,new FrameLayout.LayoutParams(-1,-1));
  homeView=buildHome();
  root.addView(homeView,new FrameLayout.LayoutParams(-1,-1));
  drawerView=buildDrawer(); drawerView.setVisibility(View.GONE);
  root.addView(drawerView,new FrameLayout.LayoutParams(-1,-1));
  root.setOnDragListener((v,ev)->handleDragEdge(ev));
  setContentView(root);
  tick(); fetchWeather();
 }
 @Override protected void onStart(){super.onStart();try{widgetHost.startListening();}catch(Exception ignored){}}
 @Override protected void onStop(){super.onStop();try{widgetHost.stopListening();}catch(Exception ignored){}}
 @Override protected void onResume(){super.onResume();tick();long interval=(powerSaver()?3:1)*60*60*1000L;
  if(System.currentTimeMillis()-lastWeather>interval)fetchWeather();}
 @Override protected void onNewIntent(Intent i){super.onNewIntent(i);closeDrawer();}
 @Override public void onBackPressed(){if(drawerView.getVisibility()==View.VISIBLE)closeDrawer();else if(editMode)setEditMode(false);}
 @Override public boolean dispatchTouchEvent(MotionEvent e){
  if(e.getAction()==MotionEvent.ACTION_DOWN){downY=e.getY();downX=e.getX();downT=System.currentTimeMillis();}
  if(e.getAction()==MotionEvent.ACTION_UP&&System.currentTimeMillis()-downT<600){
   float dy=e.getY()-downY;
   float dx=e.getX()-downX;
   if(drawerView.getVisibility()!=View.VISIBLE&&Math.abs(dx)<dp(24)&&Math.abs(dy)<dp(24)){
    long now=System.currentTimeMillis();
    if(prefs().getBoolean("gestureDoubleTap",true)&&now-lastTapT<350
     &&Math.abs(e.getX()-lastTapX)<dp(60)&&Math.abs(e.getY()-lastTapY)<dp(60)){
     lastTapT=0;openDrawer();
     if(searchEt!=null)searchEt.requestFocus();
    }else{lastTapT=now;lastTapX=e.getX();lastTapY=e.getY();}
   }
   if(drawerView.getVisibility()!=View.VISIBLE&&prefs().getBoolean("gestureSwipeDown",true)
    &&dy>dp(110)&&Math.abs(dx)<dp(70)&&downY<dp(300))expandNotifications();
   else if(drawerView.getVisibility()!=View.VISIBLE&&Math.abs(dx)>dp(90)&&Math.abs(dy)<dp(70))
    switchPage(dx<0?1:-1);
   else if(dy<-dp(90)&&!editMode&&drawerView.getVisibility()!=View.VISIBLE)openDrawer();
   else if(dy>dp(110)&&drawerView.getVisibility()==View.VISIBLE
    &&(drawerScroll==null||drawerScroll.getScrollY()==0)&&downY<dp(240))closeDrawer();
  }
  return super.dispatchTouchEvent(e);
 }

 boolean handleDragEdge(DragEvent ev){
  if(ev.getAction()==DragEvent.ACTION_DRAG_LOCATION){
   int w=getWindow().getDecorView().getWidth();float x=ev.getX();
   int dir=x<dp(30)?-1:(x>w-dp(30)?1:0);
   if(dir!=0&&currentPage+dir>=0&&currentPage+dir<pages.size()&&!dragSwitchPending){
    dragSwitchPending=true;final int d=dir;
    handler.postDelayed(()->{dragSwitchPending=false;switchPage(d);},700);
   }
   return true;
  }
  if(ev.getAction()==DragEvent.ACTION_DRAG_ENDED){dragSwitchPending=false;return true;}
  return ev.getAction()==DragEvent.ACTION_DRAG_STARTED;
 }
 Folder defaultFolder(String name,String[] pkgs){
  Folder f=new Folder(name);
  for(String pk:pkgs)if(byPkg(pk)!=null)f.pkgs.add(pk);
  return f;
 }
 void expandNotifications(){
  try{
   Object sb=getSystemService("statusbar");
   java.lang.reflect.Method m=sb.getClass().getMethod("expandNotificationsPanel");
   m.invoke(sb);
  }catch(Exception e){Toast.makeText(this,"此系统不支持下滑通知",Toast.LENGTH_SHORT).show();}
 }
 void switchPage(int delta){
  int np=currentPage+delta;
  if(np<0||np>=pages.size())return;
  currentPage=np;expandedFolder=-1;renderAll();
  if(animOn()&&homeView!=null){homeView.setAlpha(0.4f);homeView.animate().alpha(1f).setDuration(180).start();}
  Toast.makeText(this,"第 "+(currentPage+1)+" 页 / 共 "+pages.size()+" 页",Toast.LENGTH_SHORT).show();
 }
 void renderAll(){renderWidgets();renderGrid();renderFolders();updateDots();}
 void updateDots(){
  if(pageDots==null)return;
  StringBuilder sb=new StringBuilder();
  for(int i=0;i<pages.size();i++)sb.append(i==currentPage?"● ":"○ ");
  pageDots.setText(sb.toString().trim()+"  "+(currentPage+1)+"/"+pages.size());
 }
 TextView editBtn(String s,View.OnClickListener click){
  TextView t=new TextView(this);t.setText(s);t.setTextSize(12);t.setTextColor(0xFFC25E84);
  t.setGravity(Gravity.CENTER);t.setBackground(cardBg(0xFFFFFFFF,16));
  t.setPadding(dp(10),dp(6),dp(10),dp(6));
  LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-2,-2);lp.setMargins(0,0,dp(6),0);
  t.setLayoutParams(lp);t.setOnClickListener(click);return t;
 }
 void addPage(){
  pages.add(new Page());currentPage=pages.size()-1;expandedFolder=-1;
  savePages();renderAll();
  Toast.makeText(this,"已新增第 "+pages.size()+" 页，长按空白加小组件",Toast.LENGTH_SHORT).show();
 }
 void deletePage(){
  if(pages.size()<=1){Toast.makeText(this,"只剩一页，不能删",Toast.LENGTH_SHORT).show();return;}
  Page removed=pages.remove(currentPage);
  currentPage=Math.max(0,currentPage-1);
  for(String pk:removed.apps)if(!curApps().contains(pk))curApps().add(pk);
  curFolders().addAll(removed.folders);
  curWidgets().addAll(removed.widgets);
  expandedFolder=-1;savePages();renderAll();
  Toast.makeText(this,"已删除该页，应用移到当前页",Toast.LENGTH_SHORT).show();
 }
 // ---- themes ----
 // name, base, grad2, grad3, ink, sub, accent, cardRgb
 static final Object[][] THEMES={
  {"粉色可爱",0xFFFFF6EC,0xFFFFE9F0,0xFFF1E6F7,0xFF4A3540,0xFFA07E8C,0xFFF28BB4,0xFFFFF8EE},
  {"蓝色卡片",0xFFEAF3FF,0xFFDCEBFF,0xFFF3F8FF,0xFF24344D,0xFF7A8CA8,0xFF4A90D9,0xFFFFFFFF},
  {"深色信息",0xFF17181F,0xFF22232E,0xFF2B2D3A,0xFFF2F2F7,0xFFA8AAB8,0xFF7CC4FF,0xFF2E3040},
  {"星轨",0xFFF4F1FA,0xFFE9E4F7,0xFFFFF3E6,0xFF3D3654,0xFF8B84A8,0xFF8B7CC8,0xFFFFFFFF},
  {"极简白",0xFFFFFFFF,0xFFF7F7F7,0xFFFFFFFF,0xFF222222,0xFF999999,0xFF333333,0xFFFFFFFF},
  {"薄荷清新",0xFFEAF7F0,0xFFDFF3E8,0xFFF6FFFA,0xFF24473A,0xFF7FA396,0xFF3DBE8B,0xFFFFFFFF},
  {"暖橙治愈",0xFFFFF3E0,0xFFFFE8CC,0xFFFFF8EE,0xFF4D3824,0xFFA88A6E,0xFFF2994A,0xFFFFFBF2}};
 int themeIdx(){
  int idx=Math.min(prefs().getInt("theme",0),THEMES.length-1);
  if(prefs().getBoolean("autoDark",false)){
   int h=Calendar.getInstance().get(Calendar.HOUR_OF_DAY);
   if(h>=19||h<7)return 2;
  }
  return idx;
 }
 int themeColor(int col){return (Integer)THEMES[themeIdx()][col];}
 int ink(){return themeColor(4);}
 int sub(){return themeColor(5);}
 int accent(){return themeColor(6);}
 boolean powerSaver(){return prefs().getBoolean("powerSaver",false);}
 boolean animOn(){return prefs().getBoolean("anim",true)&&!powerSaver();}
 // ---- appearance ----
 static final int[] BASE_COLORS={0xFFFFF6EC,0xFFFFF1F4,0xFFEAF7F0,0xFFEAF3FF,0xFFF3EFFF,0xFFFFF3E0};
 static final String[] BASE_NAMES={"奶油粉","樱花粉","薄荷绿","天空蓝","香芋紫","暖橙"};
 int alphaPct(String key,int def){return prefs().getInt(key,def);}
 int withAlpha(int rgb,int pct){
  int a=Math.max(0,Math.min(255,pct*255/100));
  return (a<<24)|(rgb&0x00FFFFFF);
 }
 int cardColor(int rgb){return withAlpha(themeIdx()==2?themeColor(7):rgb,alphaPct("alphaCard",90));}
 int dockColor(int rgb){return withAlpha(rgb,alphaPct("alphaDock",70));}
 int folderColor(int rgb){return withAlpha(rgb,alphaPct("alphaFolder",80));}
 int baseColor(){return prefs().contains("baseColor")?BASE_COLORS[Math.min(prefs().getInt("baseColor",0),BASE_COLORS.length-1)]:themeColor(1);}
 void refreshHome(){
  if(rootView==null)return;
  rootView.removeView(homeView);
  homeView=buildHome();
  rootView.addView(homeView,1,new FrameLayout.LayoutParams(-1,-1));
  if(editMode&&editScroll!=null)editScroll.setVisibility(View.VISIBLE);
  bgView.invalidate();tick();
 }
 void appearanceDialog(){
  LinearLayout box=new LinearLayout(this);box.setOrientation(LinearLayout.VERTICAL);
  box.setPadding(dp(20),dp(8),dp(20),dp(8));
  TextView thLb=new TextView(this);thLb.setText("预设主题（一键切换）");
  thLb.setTextColor(ink());thLb.setTextSize(14);box.addView(thLb);
  HorizontalScrollView thScroll=new HorizontalScrollView(this);
  LinearLayout thRow=new LinearLayout(this);thRow.setOrientation(LinearLayout.HORIZONTAL);
  thRow.setPadding(0,dp(8),0,dp(12));
  for(int i=0;i<THEMES.length;i++){
   final int idx=i;
   LinearLayout item=new LinearLayout(this);item.setOrientation(LinearLayout.VERTICAL);
   item.setGravity(Gravity.CENTER);
   TextView sw=new TextView(this);sw.setText(prefs().getInt("theme",0)==i?"✓":"");
   sw.setGravity(Gravity.CENTER);sw.setTextColor((Integer)THEMES[i][6]);sw.setTextSize(18);
   GradientDrawable g=new GradientDrawable(GradientDrawable.Orientation.TL_BR,
    new int[]{(Integer)THEMES[i][1],(Integer)THEMES[i][3]});
   g.setCornerRadius(dp(16));g.setStroke(dp(1),0xFFE8C9D4);sw.setBackground(g);
   sw.setLayoutParams(new LinearLayout.LayoutParams(dp(64),dp(72)));
   TextView nm=new TextView(this);nm.setText((String)THEMES[i][0]);nm.setTextSize(11);
   nm.setTextColor(ink());nm.setGravity(Gravity.CENTER);nm.setPadding(0,dp(4),0,0);
   item.addView(sw);item.addView(nm);
   LinearLayout.LayoutParams ilp=new LinearLayout.LayoutParams(-2,-2);ilp.setMargins(dp(4),0,dp(4),0);
   item.setLayoutParams(ilp);
   item.setOnClickListener(v->{
    prefs().edit().putInt("theme",idx).remove("baseColor").remove("bgImage").apply();
    Toast.makeText(this,"主题："+THEMES[idx][0],Toast.LENGTH_SHORT).show();
    if(prefs().getBoolean("syncWallpaper",false))syncSystemWallpaper();
    refreshHome();});
   thRow.addView(item);
  }
  thScroll.addView(thRow);box.addView(thScroll);
  LinearLayout wpRow=new LinearLayout(this);wpRow.setOrientation(LinearLayout.HORIZONTAL);
  wpRow.addView(editBtn("选相册图片",v->pickWallpaper()));
  wpRow.addView(editBtn("清除图片",v->{prefs().edit().remove("bgImage").apply();bgView.invalidate();}));
  TextView syncLb=new TextView(this);syncLb.setText("同步系统壁纸");syncLb.setTextSize(13);
  syncLb.setTextColor(ink());wpRow.addView(syncLb);
  Switch syncSw=new Switch(this);syncSw.setChecked(prefs().getBoolean("syncWallpaper",false));
  syncSw.setOnCheckedChangeListener((b,c)->{prefs().edit().putBoolean("syncWallpaper",c).apply();
   if(c)syncSystemWallpaper();});
  wpRow.addView(syncSw);
  box.addView(wpRow);
  String[][] rows={{"背景透明度","alphaBg","100"},{"卡片透明度","alphaCard","90"},
   {"Dock透明度","alphaDock","70"},{"文件夹透明度","alphaFolder","80"}};
  for(String[] r:rows){
   final String key=r[1];
   TextView lb=new TextView(this);
   lb.setText(r[0]+"  "+alphaPct(key,Integer.parseInt(r[2]))+"%");
   lb.setTextColor(ink());lb.setTextSize(14);box.addView(lb);
   SeekBar sb=new SeekBar(this);sb.setMax(100);
   sb.setProgress(alphaPct(key,Integer.parseInt(r[2])));
   sb.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){
    public void onProgressChanged(SeekBar b,int v,boolean u){
     lb.setText(r[0]+"  "+v+"%");
     if(u)prefs().edit().putInt(key,v).apply();
    }
    public void onStartTrackingTouch(SeekBar b){}
    public void onStopTrackingTouch(SeekBar b){refreshHome();}
   });
   box.addView(sb);
  }
  TextView cl=new TextView(this);cl.setText("底色");cl.setTextColor(ink());cl.setTextSize(14);
  cl.setPadding(0,dp(10),0,dp(6));box.addView(cl);
  LinearLayout swatches=new LinearLayout(this);swatches.setOrientation(LinearLayout.HORIZONTAL);
  for(int i=0;i<BASE_COLORS.length;i++){
   final int idx=i;
   TextView sw=new TextView(this);sw.setText(prefs().getInt("baseColor",0)==i?"✓":"");
   sw.setGravity(Gravity.CENTER);sw.setTextColor(accent());sw.setTextSize(16);
   GradientDrawable g=new GradientDrawable();g.setColor(BASE_COLORS[i]);
   g.setCornerRadius(dp(14));g.setStroke(dp(1),0xFFE8C9D4);
   sw.setBackground(g);
   LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,dp(44),1);
   lp.setMargins(dp(3),0,dp(3),0);sw.setLayoutParams(lp);
   sw.setOnClickListener(v->{prefs().edit().putInt("baseColor",idx).apply();
    Toast.makeText(this,"底色："+BASE_NAMES[idx],Toast.LENGTH_SHORT).show();refreshHome();});
   swatches.addView(sw);
  }
  box.addView(swatches);
  ScrollView sv=new ScrollView(this);sv.addView(box);
  new AlertDialog.Builder(this).setTitle("外观设置").setView(sv)
   .setPositiveButton("完成",null).show();
 }
 void pickWallpaper(){
  Intent it=new Intent(Intent.ACTION_OPEN_DOCUMENT);
  it.setType("image/*");it.addCategory(Intent.CATEGORY_OPENABLE);
  it.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION|Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
  try{startActivityForResult(it,2004);}catch(Exception e){
   Toast.makeText(this,"打不开相册",Toast.LENGTH_SHORT).show();}
 }
 void syncSystemWallpaper(){
  new Thread(()->{
   try{
    WallpaperManager wm=WallpaperManager.getInstance(this);
    String uri=prefs().getString("bgImage",null);
    if(uri!=null){
     try(InputStream in=getContentResolver().openInputStream(Uri.parse(uri))){
      wm.setStream(in);
     }
    }else{
     Bitmap bm=Bitmap.createBitmap(720,1280,Bitmap.Config.ARGB_8888);
     Canvas cv=new Canvas(bm);Paint pp=new Paint();
     pp.setShader(new LinearGradient(0,0,720,1280,
      new int[]{themeColor(1),themeColor(2),themeColor(3)},null,Shader.TileMode.CLAMP));
     cv.drawRect(0,0,720,1280,pp);
     wm.setBitmap(bm);bm.recycle();
    }
    handler.post(()->Toast.makeText(this,"系统壁纸已同步",Toast.LENGTH_SHORT).show());
   }catch(Exception e){
    handler.post(()->Toast.makeText(this,"同步壁纸失败",Toast.LENGTH_SHORT).show());
   }
  }).start();
 }
 void moreSettings(){
  LinearLayout box=new LinearLayout(this);box.setOrientation(LinearLayout.VERTICAL);
  box.setPadding(dp(20),dp(8),dp(20),dp(8));
  addSeek(box,"桌面列数","homeCols",4,3,3);
  addSeek(box,"桌面行数(间距)","homeRows",3,2,3);
  addSeek(box,"图标大小","homeIcon",56,44,24);
  addSeek(box,"Dock数量","dockCount",5,3,4);
  addSwitch(box,"显示应用标签","showLabels",true);
  addSwitch(box,"24小时时钟","clock24",true);
  addSwitch(box,"深色自动(19点-7点)","autoDark",false);
  addSwitch(box,"动画","anim",true);
  addSwitch(box,"省电模式(天气3小时/无装饰动画)","powerSaver",false);
  addSwitch(box,"双击打开搜索","gestureDoubleTap",true);
  addSwitch(box,"下滑打开通知","gestureSwipeDown",true);
  LinearLayout row1=new LinearLayout(this);row1.setOrientation(LinearLayout.HORIZONTAL);
  row1.setPadding(0,dp(14),0,0);
  row1.addView(editBtn("常用排序",v->{
   Collections.sort(curApps(),(x,y)->
    Integer.compare(prefs().getInt("use_"+y,0),prefs().getInt("use_"+x,0)));
   savePages();renderGrid();Toast.makeText(this,"已按常用排序",Toast.LENGTH_SHORT).show();}));
  row1.addView(editBtn("名称排序",v->{
   Collections.sort(curApps(),(x,y)->{
    AppItem a=byPkg(x),b=byPkg(y);
    return (a==null?x:a.label).compareTo(b==null?y:b.label);});
   savePages();renderGrid();}));
  box.addView(row1);
  LinearLayout row2=new LinearLayout(this);row2.setOrientation(LinearLayout.HORIZONTAL);
  row2.setPadding(0,dp(10),0,0);
  row2.addView(editBtn("备份布局",v->{
   prefs().edit().putString("backupJson",prefs().getString("pagesJson","")).apply();
   ClipboardManager cm=(ClipboardManager)getSystemService(CLIPBOARD_SERVICE);
   cm.setPrimaryClip(ClipData.newPlainText("layout",prefs().getString("pagesJson","")));
   Toast.makeText(this,"已备份并复制到剪贴板",Toast.LENGTH_SHORT).show();}));
  row2.addView(editBtn("恢复备份",v->{
   String b=prefs().getString("backupJson","");
   if(b.isEmpty()){Toast.makeText(this,"还没有备份",Toast.LENGTH_SHORT).show();return;}
   prefs().edit().putString("pagesJson",b).apply();loadPages();renderAll();
   Toast.makeText(this,"已恢复备份",Toast.LENGTH_SHORT).show();}));
  row2.addView(editBtn("剪贴板导入",v->{
   ClipboardManager cm=(ClipboardManager)getSystemService(CLIPBOARD_SERVICE);
   try{
    String t=String.valueOf(cm.getPrimaryClip().getItemAt(0).getText());
    new org.json.JSONArray(t);
    prefs().edit().putString("pagesJson",t).apply();loadPages();renderAll();
    Toast.makeText(this,"已导入布局",Toast.LENGTH_SHORT).show();
   }catch(Exception e){Toast.makeText(this,"剪贴板不是布局数据",Toast.LENGTH_SHORT).show();}
  }));
  box.addView(row2);
  LinearLayout row3=new LinearLayout(this);row3.setOrientation(LinearLayout.HORIZONTAL);
  row3.setPadding(0,dp(10),0,0);
  row3.addView(editBtn("重置预设",v->new AlertDialog.Builder(this).setTitle("重置预设？")
   .setMessage("页面、文件夹、小组件和外观恢复默认")
   .setPositiveButton("重置",(d,w)->{
    for(Page pg:pages)for(WidgetItem wi:pg.widgets)widgetHost.deleteAppWidgetId(wi.id);
    prefs().edit().remove("pagesJson").remove("homeApps").remove("foldersJson")
     .remove("theme").remove("baseColor").remove("bgImage").apply();
    currentPage=0;loadPages();refreshHome();
    Toast.makeText(this,"已重置",Toast.LENGTH_SHORT).show();})
   .setNegativeButton("取消",null).show()));
  box.addView(row3);
  ScrollView sv=new ScrollView(this);sv.addView(box);
  new AlertDialog.Builder(this).setTitle("更多设置").setView(sv)
   .setPositiveButton("完成",null).show();
 }
 void addSeek(LinearLayout box,String label,String key,int def,int min,int range){
  TextView lb=new TextView(this);lb.setText(label+"  "+prefs().getInt(key,def));
  lb.setTextColor(ink());lb.setTextSize(14);box.addView(lb);
  SeekBar sb=new SeekBar(this);sb.setMax(range);sb.setProgress(prefs().getInt(key,def)-min);
  sb.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){
   public void onProgressChanged(SeekBar b,int v,boolean u){
    lb.setText(label+"  "+(v+min));
    if(u)prefs().edit().putInt(key,v+min).apply();
   }
   public void onStartTrackingTouch(SeekBar b){}
   public void onStopTrackingTouch(SeekBar b){refreshHome();}
  });
  box.addView(sb);
 }
 void addSwitch(LinearLayout box,String label,String key,boolean def){
  LinearLayout row=new LinearLayout(this);row.setOrientation(LinearLayout.HORIZONTAL);
  row.setGravity(Gravity.CENTER_VERTICAL);row.setPadding(0,dp(8),0,0);
  TextView lb=new TextView(this);lb.setText(label);lb.setTextColor(ink());lb.setTextSize(14);
  row.addView(lb,new LinearLayout.LayoutParams(0,-2,1));
  Switch sw=new Switch(this);sw.setChecked(prefs().getBoolean(key,def));
  sw.setOnCheckedChangeListener((b,c)->{prefs().edit().putBoolean(key,c).apply();refreshHome();});
  row.addView(sw);box.addView(row);
 }
 LinearLayout buildHome(){
  LinearLayout col=new LinearLayout(this);col.setOrientation(LinearLayout.VERTICAL);
  col.setPadding(dp(18),dp(50),dp(18),dp(14));
  // top row: clock card left, weather right
  LinearLayout top=new LinearLayout(this);top.setOrientation(LinearLayout.HORIZONTAL);
  top.setGravity(Gravity.CENTER_VERTICAL);
  LinearLayout clockCard=new LinearLayout(this);clockCard.setOrientation(LinearLayout.VERTICAL);
  clockCard.setGravity(Gravity.CENTER);
  clockCard.setBackground(cardBg(cardColor(0xFFFFF8EE),30));clockCard.setPadding(dp(14),dp(16),dp(14),dp(16));
  TextView heart=new TextView(this);heart.setText("♥");heart.setTextSize(16);
  heart.setTextColor(0xFFF2B8C6);heart.setGravity(Gravity.CENTER);
  clockCard.addView(heart);
  clockTv=new TextView(this);clockTv.setTextSize(46);clockTv.setTextColor(ink());
  clockTv.setTypeface(Typeface.create("sans-serif",Typeface.BOLD));clockTv.setGravity(Gravity.CENTER);
  clockCard.addView(clockTv);
  dateTv=new TextView(this);dateTv.setTextSize(13);dateTv.setTextColor(sub());dateTv.setGravity(Gravity.CENTER);
  clockCard.addView(dateTv);
  clockCard.setOnClickListener(v->openEntry(new Entry("时钟","com.sec.android.app.clockpackage",AlarmClock.ACTION_SHOW_ALARMS)));
  top.addView(clockCard,new LinearLayout.LayoutParams(0,-2,1.15f));
  LinearLayout weatherBox=new LinearLayout(this);weatherBox.setOrientation(LinearLayout.VERTICAL);
  weatherBox.setGravity(Gravity.CENTER);
  weatherIconTv=new TextView(this);weatherIconTv.setText("⛅");weatherIconTv.setTextSize(38);
  weatherIconTv.setGravity(Gravity.CENTER);
  weatherBox.addView(weatherIconTv);
  weatherTv=new TextView(this);weatherTv.setText("--°");weatherTv.setTextSize(36);
  weatherTv.setTextColor(ink());weatherTv.setGravity(Gravity.CENTER);
  weatherBox.addView(weatherTv);
  weatherSubTv=new TextView(this);weatherSubTv.setText("天气加载中…");weatherSubTv.setTextSize(13);
  weatherSubTv.setTextColor(sub());weatherSubTv.setGravity(Gravity.CENTER);
  weatherBox.addView(weatherSubTv);
  weatherBox.setOnClickListener(v->fetchWeather());
  weatherBox.setOnLongClickListener(v->{changeCity();return true;});
  LinearLayout.LayoutParams wp=new LinearLayout.LayoutParams(0,-2,1);wp.setMargins(dp(10),0,0,0);
  top.addView(weatherBox,wp);
  col.addView(top);
  // search pill
  LinearLayout search=new LinearLayout(this);search.setOrientation(LinearLayout.HORIZONTAL);
  search.setGravity(Gravity.CENTER_VERTICAL);
  search.setBackground(cardBg(cardColor(0xFFFFFFFF),26));search.setPadding(dp(18),dp(13),dp(18),dp(13));
  TextView sIcon=new TextView(this);sIcon.setText("🔍");sIcon.setTextSize(16);
  search.addView(sIcon);
  TextView sHint=new TextView(this);sHint.setText("  搜索应用");sHint.setTextSize(15);sHint.setTextColor(sub());
  search.addView(sHint,new LinearLayout.LayoutParams(0,-2,1));
  TextView sHeart=new TextView(this);sHeart.setText("♥");sHeart.setTextSize(15);sHeart.setTextColor(accent());
  search.addView(sHeart);
  search.setOnClickListener(v->openDrawer());
  LinearLayout.LayoutParams sp=new LinearLayout.LayoutParams(-1,-2);sp.setMargins(0,dp(18),0,0);
  col.addView(search,sp);
  // festival pill
  calTv=new TextView(this);calTv.setTextSize(13);calTv.setTextColor(0xFFC25E84);
  calTv.setGravity(Gravity.CENTER);calTv.setBackground(cardBg(cardColor(0xFFFFE3EE),18));
  calTv.setPadding(dp(14),dp(7),dp(14),dp(7));
  calTv.setOnClickListener(v->openCalendar());
  LinearLayout.LayoutParams calP=new LinearLayout.LayoutParams(-2,-2);
  calP.gravity=Gravity.CENTER_HORIZONTAL;calP.setMargins(0,dp(12),0,0);
  col.addView(calTv,calP);
  // edit bar (hidden until long-press)
  editBar=new LinearLayout(this);editBar.setOrientation(LinearLayout.HORIZONTAL);
  editBar.setGravity(Gravity.CENTER_VERTICAL);
  editBar.setBackground(cardBg(cardColor(0xFFFFE3EE),20));editBar.setPadding(dp(14),dp(8),dp(8),dp(8));
  TextView editHint=new TextView(this);editHint.setText("编辑桌面");
  editHint.setTextSize(12);editHint.setTextColor(0xFFC25E84);
  editBar.addView(editHint,new LinearLayout.LayoutParams(0,-2,1));
  editBar.addView(editBtn("＋页",v->addPage()));
  editBar.addView(editBtn("删页",v->deletePage()));
  editBar.addView(editBtn("＋组件",v->pickWidget()));
  editBar.addView(editBtn("外观",v->appearanceDialog()));
  editBar.addView(editBtn("更多",v->moreSettings()));
  editBar.addView(editBtn("撤销",v->undo()));
  TextView newFolder=new TextView(this);newFolder.setText("＋文件夹");newFolder.setTextSize(13);
  newFolder.setTextColor(0xFFC25E84);newFolder.setGravity(Gravity.CENTER);
  newFolder.setBackground(cardBg(0xFFFFFFFF,16));newFolder.setPadding(dp(12),dp(6),dp(12),dp(6));
  newFolder.setOnClickListener(v->createFolder());
  LinearLayout.LayoutParams nfP=new LinearLayout.LayoutParams(-2,-2);nfP.setMargins(0,0,dp(8),0);
  editBar.addView(newFolder,nfP);
  TextView done=new TextView(this);done.setText("完成");done.setTextSize(14);
  done.setTextColor(0xFFFFFFFF);done.setGravity(Gravity.CENTER);
  done.setBackground(cardBg(accent(),16));done.setPadding(dp(16),dp(6),dp(16),dp(6));
  done.setOnClickListener(v->setEditMode(false));
  editBar.addView(done);
  editScroll=new HorizontalScrollView(this);editScroll.setHorizontalScrollBarEnabled(false);
  editScroll.addView(editBar);
  editScroll.setVisibility(editMode?View.VISIBLE:View.GONE);
  LinearLayout.LayoutParams ebP=new LinearLayout.LayoutParams(-1,-2);ebP.setMargins(0,dp(12),0,0);
  col.addView(editScroll,ebP);
  // home apps grid: saved layout, long-press to drag / edit
  loadPages();
  widgetBox=new LinearLayout(this);widgetBox.setOrientation(LinearLayout.VERTICAL);
  widgetBox.setOnDragListener((v,ev)->{if(ev.getAction()==DragEvent.ACTION_DROP)handleWidgetDrop(ev);return true;});
  col.addView(widgetBox);
  gridBox=new LinearLayout(this);gridBox.setOrientation(LinearLayout.VERTICAL);
  gridBox.setOnDragListener((v,ev)->{
   if(ev.getAction()==DragEvent.ACTION_DROP){
    String data=String.valueOf(ev.getClipData().getItemAt(0).getText());
    String[] parts=data.split(":",3);
    if("widget".equals(parts[0]))handleWidgetDrop(ev);
    else if("folder".equals(parts[0])&&parts.length==3){
     String pkg=parts[2];int fi=Integer.parseInt(parts[1]);
     if(fi>=0&&fi<curFolders().size())curFolders().get(fi).pkgs.remove(pkg);
     if(!curApps().contains(pkg))curApps().add(pkg);
     saveFolders();saveHomePkgs();renderGrid();renderFolders();
     Toast.makeText(this,"已移到桌面",Toast.LENGTH_SHORT).show();
    }
   }
   return true;
  });
  col.addView(gridBox);
  renderWidgets();renderGrid();
  // editable folder cards
  foldersBox=new LinearLayout(this);foldersBox.setOrientation(LinearLayout.VERTICAL);
  col.addView(foldersBox);
  renderFolders();
  pageDots=new TextView(this);pageDots.setTextSize(12);pageDots.setTextColor(accent());
  pageDots.setGravity(Gravity.CENTER);pageDots.setPadding(0,dp(10),0,0);
  col.addView(pageDots);updateDots();
  View spacer=new View(this);
  spacer.setOnLongClickListener(v->{pickWidget();return true;});col.addView(spacer,new LinearLayout.LayoutParams(-1,0,1));
  // dock (count configurable)
  LinearLayout dock=new LinearLayout(this);dock.setOrientation(LinearLayout.HORIZONTAL);
  dock.setGravity(Gravity.CENTER_VERTICAL);
  dock.setBackground(cardBg(dockColor(themeIdx()==2?themeColor(7):0xFFFFFFFF),30));
  dock.setPadding(dp(12),dp(10),dp(12),dp(10));
  Entry[] dockEntries={
   new Entry("电话","com.samsung.android.dialer",Intent.ACTION_DIAL),
   new Entry("信息","com.samsung.android.messaging",Intent.ACTION_SENDTO),
   new Entry("浏览器","com.sec.android.app.sbrowser",Intent.ACTION_VIEW),
   new Entry("相机","com.sec.android.app.camera",MediaStore.ACTION_IMAGE_CAPTURE),
   new Entry("相册","com.sec.android.gallery3d",Intent.ACTION_VIEW),
   new Entry("设置","com.android.settings",Settings.ACTION_SETTINGS)};
  int dockCount=prefs().getInt("dockCount",5);
  List<AppItem> dockApps=new ArrayList<>();
  for(Entry e:dockEntries)addIf(dockApps,e);
  int show=Math.min(Math.max(2,dockCount-1),dockApps.size());
  int half=show/2;
  for(int i=0;i<half;i++)dock.addView(dockCell(dockApps.get(i)),new LinearLayout.LayoutParams(0,-2,1));
  LinearLayout all=new LinearLayout(this);all.setOrientation(LinearLayout.VERTICAL);all.setGravity(Gravity.CENTER);
  TextView dots=new TextView(this);dots.setText("⠿");dots.setTextSize(32);dots.setTextColor(accent());
  dots.setGravity(Gravity.CENTER);dots.setLayoutParams(new LinearLayout.LayoutParams(dp(54),dp(54)));
  all.addView(dots);all.setOnClickListener(v->openDrawer());
  dock.addView(all,new LinearLayout.LayoutParams(0,-2,1));
  for(int i=half;i<show;i++)dock.addView(dockCell(dockApps.get(i)),new LinearLayout.LayoutParams(0,-2,1));
  col.addView(dock);
  return col;
 }
 View dockCell(AppItem a){
  LinearLayout cell=new LinearLayout(this);cell.setOrientation(LinearLayout.VERTICAL);cell.setGravity(Gravity.CENTER);
  ImageView iv=new ImageView(this);iv.setImageDrawable(a.icon);
  iv.setLayoutParams(new LinearLayout.LayoutParams(dp(54),dp(54)));
  cell.addView(iv);
  cell.setOnClickListener(v->launch(a));
  cell.setOnLongClickListener(v->{appInfo(a);return true;});
  return cell;
 }
 void loadPages(){
  pages.clear();
  String json=prefs().getString("pagesJson",null);
  if(json!=null){
   try{
    org.json.JSONArray arr=new org.json.JSONArray(json);
    for(int i=0;i<arr.length();i++){
     org.json.JSONObject o=arr.getJSONObject(i);Page pg=new Page();
     org.json.JSONArray ap=o.optJSONArray("apps");
     if(ap!=null)for(int j=0;j<ap.length();j++)pg.apps.add(ap.getString(j));
     org.json.JSONArray fo=o.optJSONArray("folders");
     if(fo!=null)for(int j=0;j<fo.length();j++){
      org.json.JSONObject fo2=fo.getJSONObject(j);
      Folder f=new Folder(fo2.optString("name","文件夹"));
      org.json.JSONArray pk=fo2.optJSONArray("pkgs");
      if(pk!=null)for(int k=0;k<pk.length();k++)f.pkgs.add(pk.getString(k));
      pg.folders.add(f);
     }
     org.json.JSONArray wi=o.optJSONArray("widgets");
     if(wi!=null)for(int j=0;j<wi.length();j++){
      org.json.JSONObject wo=wi.getJSONObject(j);
      WidgetItem w=new WidgetItem(wo.optInt("id",-1));
      w.w=wo.optInt("w",320);w.h=wo.optInt("h",140);
      if(w.id>0)pg.widgets.add(w);
     }
     pages.add(pg);
    }
    if(!pages.isEmpty()){currentPage=Math.min(currentPage,pages.size()-1);return;}
   }catch(Exception ignored){}
  }
  // migrate from v1.3 single page
  Page pg=new Page();
  if(prefs().contains("homeApps")){
   String saved=prefs().getString("homeApps","");
   if(!saved.isEmpty())for(String pk:saved.split(","))if(!pk.isEmpty())pg.apps.add(pk);
  }else{
   List<AppItem> apps=commonApps();
   for(int i=0;i<Math.min(12,apps.size());i++)pg.apps.add(apps.get(i).pkg);
  }
  String fjson=prefs().getString("foldersJson",null);
  if(fjson!=null){
   try{
    org.json.JSONArray arr=new org.json.JSONArray(fjson);
    for(int i=0;i<arr.length();i++){
     org.json.JSONObject o=arr.getJSONObject(i);
     Folder f=new Folder(o.optString("name","文件夹"));
     org.json.JSONArray pk=o.optJSONArray("pkgs");
     if(pk!=null)for(int j=0;j<pk.length();j++)f.pkgs.add(pk.getString(j));
     pg.folders.add(f);
    }
   }catch(Exception ignored){}
  }
  if(pg.folders.isEmpty()){
   pg.folders.add(defaultFolder("社交",new String[]{"com.tencent.mm","com.tencent.mobileqq","com.ss.android.ugc.aweme","tv.danmaku.bili"}));
   pg.folders.add(defaultFolder("工具",new String[]{"app.operit","com.github.metacubex.clash.meta","com.xlm.calculator","com.android.settings","com.sec.android.app.myfiles","org.breezyweather"}));
  }
  pages.add(pg);currentPage=0;savePages();
 }
 void savePages(){
  try{
   org.json.JSONArray arr=new org.json.JSONArray();
   for(Page pg:pages){
    org.json.JSONObject o=new org.json.JSONObject();
    org.json.JSONArray ap=new org.json.JSONArray();
    for(String x:pg.apps)ap.put(x);o.put("apps",ap);
    org.json.JSONArray fo=new org.json.JSONArray();
    for(Folder f:pg.folders){
     org.json.JSONObject fo2=new org.json.JSONObject();fo2.put("name",f.name);
     org.json.JSONArray pk=new org.json.JSONArray();
     for(String x:f.pkgs)pk.put(x);fo2.put("pkgs",pk);fo.put(fo2);
    }
    o.put("folders",fo);
    org.json.JSONArray wi=new org.json.JSONArray();
    for(WidgetItem w:pg.widgets){
     org.json.JSONObject wo=new org.json.JSONObject();
     wo.put("id",w.id);wo.put("w",w.w);wo.put("h",w.h);wi.put(wo);
    }
    o.put("widgets",wi);arr.put(o);
   }
   String json=arr.toString();
   if(!undoing&&lastSaved!=null&&!lastSaved.equals(json)){
    undoStack.add(lastSaved);
    if(undoStack.size()>20)undoStack.remove(0);
   }
   lastSaved=json;
   prefs().edit().putString("pagesJson",json).apply();
  }catch(Exception ignored){}
 }
 void saveFolders(){savePages();}
 void undo(){
  if(undoStack.isEmpty()){Toast.makeText(this,"没有可撤销的",Toast.LENGTH_SHORT).show();return;}
  String prev=undoStack.remove(undoStack.size()-1);
  undoing=true;lastSaved=prev;
  prefs().edit().putString("pagesJson",prev).apply();
  loadPages();undoing=false;renderAll();
  Toast.makeText(this,"已撤销",Toast.LENGTH_SHORT).show();
 }
 void renderFolders(){
  if(foldersBox==null)return;
  foldersBox.removeAllViews();
  for(int i=0;i<curFolders().size();i+=2){
   LinearLayout row=new LinearLayout(this);row.setOrientation(LinearLayout.HORIZONTAL);
   for(int j=i;j<Math.min(i+2,curFolders().size());j++){
    LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,-2,1);
    lp.setMargins(j%2==0?0:dp(7),dp(18),j%2==0?dp(7):0,0);
    row.addView(folderCard(j),lp);
   }
   if(i+1>=curFolders().size())row.addView(new View(this),new LinearLayout.LayoutParams(0,1,1));
   foldersBox.addView(row);
  }
 }
 void createFolder(){
  EditText et=new EditText(this);et.setHint("文件夹名字");et.setSingleLine(true);
  new AlertDialog.Builder(this).setTitle("新建文件夹").setView(et)
   .setPositiveButton("创建",(d,w)->{
    String n=et.getText().toString().trim();if(n.isEmpty())n="文件夹";
    curFolders().add(new Folder(n));saveFolders();expandedFolder=curFolders().size()-1;renderFolders();
   }).setNegativeButton("取消",null).show();
 }
 void renameFolder(int idx){
  EditText et=new EditText(this);et.setText(curFolders().get(idx).name);et.setSingleLine(true);
  et.setSelection(et.getText().length());
  new AlertDialog.Builder(this).setTitle("改名").setView(et)
   .setPositiveButton("保存",(d,w)->{
    String n=et.getText().toString().trim();if(!n.isEmpty())curFolders().get(idx).name=n;
    saveFolders();renderFolders();
   }).setNegativeButton("取消",null).show();
 }
 void deleteFolder(int idx){
  Folder f=curFolders().remove(idx);
  for(String pk:f.pkgs)if(!curApps().contains(pk))curApps().add(pk);
  if(expandedFolder==idx)expandedFolder=-1;
  saveFolders();saveHomePkgs();renderGrid();renderFolders();
  Toast.makeText(this,"已删除文件夹，应用回到桌面",Toast.LENGTH_SHORT).show();
 }
 View folderCard(final int idx){
  final Folder folder=curFolders().get(idx);
  List<AppItem> items=new ArrayList<>();
  for(String pk:folder.pkgs){AppItem a=byPkg(pk);if(a!=null)items.add(a);}
  LinearLayout wrap=new LinearLayout(this);wrap.setOrientation(LinearLayout.VERTICAL);
  LinearLayout box=new LinearLayout(this);box.setOrientation(LinearLayout.VERTICAL);
  box.setBackground(cardBg(folderColor(0xFFFFFFFF),22));box.setPadding(dp(12),dp(12),dp(12),dp(12));
  for(int i=0;i<Math.min(8,items.size());i+=4){
   LinearLayout row=new LinearLayout(this);row.setOrientation(LinearLayout.HORIZONTAL);
   if(i>0)row.setPadding(0,dp(8),0,0);
   for(int j=i;j<Math.min(i+4,items.size());j++){
    final AppItem a=items.get(j);
    ImageView iv=new ImageView(this);iv.setImageDrawable(a.icon);
    LinearLayout.LayoutParams ip=new LinearLayout.LayoutParams(dp(34),dp(34));
    ip.setMargins(dp(3),0,dp(3),0);row.addView(iv,ip);
    iv.setOnClickListener(v->launch(a)); // mini icon launches directly, no dialog
    iv.setOnLongClickListener(v->{startDrag(v,"folder:"+idx+":"+a.pkg);return true;});
   }
   box.addView(row);
  }
  if(items.isEmpty()){
   TextView empty=new TextView(this);empty.setText(editMode?"拖应用进来，或点＋":"暂无");
   empty.setTextColor(sub());empty.setTextSize(12);box.addView(empty);
  }
  wrap.addView(box);
  // label row; in edit mode also rename / add / delete
  LinearLayout labelRow=new LinearLayout(this);labelRow.setOrientation(LinearLayout.HORIZONTAL);
  labelRow.setGravity(Gravity.CENTER);labelRow.setPadding(0,dp(6),0,0);
  TextView lb=new TextView(this);lb.setText(folder.name);lb.setTextSize(12);lb.setTextColor(ink());
  lb.setGravity(Gravity.CENTER);
  labelRow.addView(lb);
  if(editMode){
   labelRow.addView(folderBtn("改名",v->renameFolder(idx)));
   labelRow.addView(folderBtn("＋",v->{addMode=true;addTargetFolder=idx;openDrawer();
    Toast.makeText(this,"点一个应用放进「"+folder.name+"」",Toast.LENGTH_SHORT).show();}));
   labelRow.addView(folderBtn("删除",v->deleteFolder(idx)));
  }
  wrap.addView(labelRow);
  // expand in place
  LinearLayout expanded=new LinearLayout(this);expanded.setOrientation(LinearLayout.VERTICAL);
  expanded.setVisibility(expandedFolder==idx?View.VISIBLE:View.GONE);
  for(int i=0;i<items.size();i+=4){
   LinearLayout row=new LinearLayout(this);row.setOrientation(LinearLayout.HORIZONTAL);
   row.setPadding(0,dp(10),0,0);
   for(int j=i;j<Math.min(i+4,items.size());j++)
    row.addView(folderCell(items.get(j),idx),new LinearLayout.LayoutParams(0,-2,1));
   for(int j=items.size();j<i+4;j++)
    row.addView(new View(this),new LinearLayout.LayoutParams(0,1,1));
   expanded.addView(row);
  }
  wrap.addView(expanded);
  View.OnClickListener toggle=v->{
   expandedFolder=expandedFolder==idx?-1:idx;renderFolders();};
  box.setOnClickListener(toggle);lb.setOnClickListener(toggle);
  // drop: home app or other folder's app moves into this folder
  box.setOnDragListener((v,ev)->{
   if(ev.getAction()==DragEvent.ACTION_DROP){
    String data=String.valueOf(ev.getClipData().getItemAt(0).getText());
    String[] parts=data.split(":",3);
    if(parts.length>=2){
     String pkg=parts[parts.length-1];
     if("home".equals(parts[0])){curApps().remove(pkg);saveHomePkgs();}
     else if("folder".equals(parts[0])&&parts.length==3){
      int from=Integer.parseInt(parts[1]);if(from==idx)return true;
      if(from>=0&&from<curFolders().size())curFolders().get(from).pkgs.remove(pkg);
     }else return true;
     if(!folder.pkgs.contains(pkg))folder.pkgs.add(pkg);
     saveFolders();renderGrid();renderFolders();
     Toast.makeText(this,"已放进「"+folder.name+"」",Toast.LENGTH_SHORT).show();
    }
   }
   return true;
  });
  return wrap;
 }
 TextView folderBtn(String s,View.OnClickListener click){
  TextView t=new TextView(this);t.setText(s);t.setTextSize(11);t.setTextColor(0xFFC25E84);
  t.setGravity(Gravity.CENTER);t.setBackground(cardBg(0xE6FFE3EE,12));
  t.setPadding(dp(10),dp(3),dp(10),dp(3));
  LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-2,-2);lp.setMargins(dp(6),0,0,0);
  t.setLayoutParams(lp);t.setOnClickListener(click);return t;
 }
 View folderCell(AppItem a,int folderIdx){
  FrameLayout wrap=new FrameLayout(this);
  View cell=appCell(a,44);
  wrap.addView(cell,new FrameLayout.LayoutParams(-1,-2));
  if(editMode){
   TextView x=new TextView(this);x.setText("✕");x.setTextSize(11);x.setTextColor(0xFFFFFFFF);
   x.setGravity(Gravity.CENTER);x.setBackground(cardBg(0xFFF28BB4,12));
   FrameLayout.LayoutParams xp=new FrameLayout.LayoutParams(dp(22),dp(22));
   xp.gravity=Gravity.TOP|Gravity.END;xp.setMargins(0,0,dp(4),0);
   wrap.addView(x,xp);
   x.setOnClickListener(v->{curFolders().get(folderIdx).pkgs.remove(a.pkg);saveFolders();renderFolders();
    Toast.makeText(this,"已从文件夹移除 "+a.label,Toast.LENGTH_SHORT).show();});
  }
  cell.setOnLongClickListener(v->{startDrag(v,"folder:"+folderIdx+":"+a.pkg);return true;});
  return wrap;
 }
 void startDrag(View v,String data){
  if(!editMode)setEditMode(true);
  ClipData cd=ClipData.newPlainText("app",data);
  v.startDragAndDrop(cd,new View.DragShadowBuilder(v),data,0);
 }
 // ---- editable home layout ----
 void saveHomePkgs(){savePages();}
 AppItem byPkg(String pkg){
  AppItem cached=appCache.get(pkg);if(cached!=null)return cached;
  try{
   Intent li=pm.getLaunchIntentForPackage(pkg);if(li==null)return null;
   ApplicationInfo ai=pm.getApplicationInfo(pkg,0);
   AppItem a=new AppItem();a.pkg=pkg;a.intent=li;
   a.label=String.valueOf(pm.getApplicationLabel(ai));a.icon=pm.getApplicationIcon(ai);
   appCache.put(pkg,a);return a;
  }catch(Exception e){return null;}
 }
 void setEditMode(boolean on){
  editMode=on;if(editScroll!=null)editScroll.setVisibility(on?View.VISIBLE:View.GONE);renderAll();
 }
 void renderGrid(){
  if(gridBox==null)return;
  gridBox.removeAllViews();
  List<AppItem> grid=new ArrayList<>();
  for(String pk:curApps()){AppItem a=byPkg(pk);if(a!=null)grid.add(a);}
  int cols=prefs().getInt("homeCols",4);
  int total=grid.size()+(editMode?1:0);
  for(int i=0;i<total;i+=cols){
   LinearLayout row=new LinearLayout(this);row.setOrientation(LinearLayout.HORIZONTAL);
   row.setPadding(0,dp(Math.max(6,28-prefs().getInt("homeRows",3)*4)),0,0);
   for(int j=i;j<Math.min(i+cols,total);j++){
    if(j<grid.size())row.addView(homeCell(grid.get(j),j),new LinearLayout.LayoutParams(0,-2,1));
    else row.addView(addCell(),new LinearLayout.LayoutParams(0,-2,1));
   }
   for(int j=total;j<i+cols;j++)row.addView(new View(this),new LinearLayout.LayoutParams(0,1,1));
   gridBox.addView(row);
  }
 }
 View homeCell(AppItem a,int index){
  FrameLayout wrap=new FrameLayout(this);
  View cell=appCell(a,prefs().getInt("homeIcon",56));
  wrap.addView(cell,new FrameLayout.LayoutParams(-1,-2));
  if(editMode){
   TextView x=new TextView(this);x.setText("✕");x.setTextSize(12);x.setTextColor(0xFFFFFFFF);
   x.setGravity(Gravity.CENTER);x.setBackground(cardBg(0xFFF28BB4,12));
   FrameLayout.LayoutParams xp=new FrameLayout.LayoutParams(dp(24),dp(24));
   xp.gravity=Gravity.TOP|Gravity.END;xp.setMargins(0,0,dp(6),0);
   wrap.addView(x,xp);
   x.setOnClickListener(v->{curApps().remove(a.pkg);saveHomePkgs();renderGrid();
    Toast.makeText(this,"已移除 "+a.label,Toast.LENGTH_SHORT).show();});
  }
  cell.setOnLongClickListener(v->{startDrag(v,"home:"+a.pkg);return true;});
  wrap.setOnDragListener((v,ev)->{
   switch(ev.getAction()){
    case DragEvent.ACTION_DRAG_ENTERED:if(animOn()){v.setScaleX(1.08f);v.setScaleY(1.08f);}return true;
    case DragEvent.ACTION_DRAG_EXITED:v.setScaleX(1f);v.setScaleY(1f);return true;
    case DragEvent.ACTION_DROP:{
     v.setScaleX(1f);v.setScaleY(1f);
     String data=String.valueOf(ev.getClipData().getItemAt(0).getText());
     String[] parts=data.split(":",3);
     String pkg=parts[parts.length-1];
     if("folder".equals(parts[0])&&parts.length==3){
      int fi=Integer.parseInt(parts[1]);
      if(fi>=0&&fi<curFolders().size())curFolders().get(fi).pkgs.remove(pkg);
      curApps().remove(pkg);
      curApps().add(Math.min(index,curApps().size()),pkg);
      saveFolders();saveHomePkgs();renderGrid();renderFolders();
     }else{
      int from=curApps().indexOf(pkg);
      if(from>=0&&from!=index){
       curApps().remove(from);
       curApps().add(Math.min(index,curApps().size()),pkg);
       saveHomePkgs();renderGrid();
      }
     }
     return true;}
    case DragEvent.ACTION_DRAG_ENDED:v.setScaleX(1f);v.setScaleY(1f);return true;
    default:return true;
   }
  });
  return wrap;
 }
 View addCell(){
  LinearLayout cell=new LinearLayout(this);cell.setOrientation(LinearLayout.VERTICAL);
  cell.setGravity(Gravity.CENTER);
  TextView plus=new TextView(this);plus.setText("＋");plus.setTextSize(28);
  plus.setTextColor(accent());plus.setGravity(Gravity.CENTER);
  plus.setBackground(cardBg(0xCCFFFFFF,18));
  plus.setLayoutParams(new LinearLayout.LayoutParams(dp(56),dp(56)));
  TextView lb=new TextView(this);lb.setText("添加");lb.setTextSize(11);lb.setTextColor(ink());
  lb.setGravity(Gravity.CENTER);lb.setPadding(0,dp(4),0,0);
  cell.addView(plus);cell.addView(lb);
  cell.setOnClickListener(v->{addMode=true;addTargetFolder=-1;openDrawer();
   Toast.makeText(this,"点一个应用添加到桌面",Toast.LENGTH_SHORT).show();});
  return cell;
 }
 TextView cardText(String s){TextView t=new TextView(this);t.setText(s);t.setTextSize(15);t.setTextColor(ink());t.setLineSpacing(dp(4),1);return t;}
 LinearLayout card(TextView inner){
  LinearLayout c=new LinearLayout(this);c.setOrientation(LinearLayout.VERTICAL);
  c.setBackground(cardBg(0xCCFFFFFF,22));c.setPadding(dp(16),dp(14),dp(16),dp(14));
  c.addView(inner);return c;
 }
 View appCell(AppItem a,int iconDp){
  LinearLayout cell=new LinearLayout(this);cell.setOrientation(LinearLayout.VERTICAL);cell.setGravity(Gravity.CENTER);
  ImageView iv=new ImageView(this);iv.setImageDrawable(a.icon);
  iv.setLayoutParams(new LinearLayout.LayoutParams(dp(iconDp),dp(iconDp)));
  TextView lb=new TextView(this);lb.setText(a.label);lb.setTextSize(11);lb.setTextColor(ink());
  lb.setGravity(Gravity.CENTER);lb.setMaxLines(1);lb.setEllipsize(TextUtils.TruncateAt.END);
  lb.setPadding(dp(2),dp(4),dp(2),0);
  cell.addView(iv);if(prefs().getBoolean("showLabels",true))cell.addView(lb);
  cell.setOnClickListener(v->launch(a));
  cell.setOnLongClickListener(v->{appInfo(a);return true;});
  return cell;
 }

 List<AppItem> commonApps(){
  Entry[] es={
   new Entry("微信","com.tencent.mm",null),new Entry("QQ","com.tencent.mobileqq",null),
   new Entry("支付宝","com.eg.android.AlipayGphone",null),new Entry("高德地图","com.autonavi.minimap",null),
   new Entry("抖音","com.ss.android.ugc.aweme",null),new Entry("淘宝","com.taobao.taobao",null),
   new Entry("京东","com.jingdong.app.mall",null),new Entry("哔哩哔哩","tv.danmaku.bili",null),
   new Entry("Aperio","app.operit",null),new Entry("Clash","com.github.metacubex.clash.meta",null),
   new Entry("日历","com.xlm.calendar",null),new Entry("计算器","com.xlm.calculator",null),
   new Entry("天气","org.breezyweather",null),new Entry("相册","com.sec.android.gallery3d",Intent.ACTION_VIEW),
   new Entry("设置","com.android.settings",Settings.ACTION_SETTINGS),
   new Entry("文件","com.sec.android.app.myfiles",null)};
  List<AppItem> out=new ArrayList<>();
  for(Entry e:es)addIf(out,e);
  return out;
 }
 void addIf(List<AppItem> out,Entry e){
  AppItem a=resolve(e);if(a!=null)out.add(a);
 }
 AppItem resolve(Entry e){
  try{
   if(e.pkg!=null){
    Intent li=pm.getLaunchIntentForPackage(e.pkg);
    if(li!=null){
     ApplicationInfo ai=pm.getApplicationInfo(e.pkg,0);
     AppItem a=new AppItem();a.pkg=e.pkg;a.intent=li;
     a.label=String.valueOf(pm.getApplicationLabel(ai));a.icon=pm.getApplicationIcon(ai);
     return a;
    }
   }
  }catch(Exception ignored){}
  if(e.action!=null){
   Intent it=new Intent(e.action);
   if(Intent.ACTION_SENDTO.equals(e.action))it.setData(Uri.parse("smsto:"));
   if(Intent.ACTION_VIEW.equals(e.action)&&"浏览器".equals(e.label))it.setData(Uri.parse("https://"));
   if(Intent.ACTION_VIEW.equals(e.action)&&"相册".equals(e.label)){it.setType("image/*");}
   ResolveInfo ri=pm.resolveActivity(it,PackageManager.MATCH_DEFAULT_ONLY);
   if(ri!=null&&!getPackageName().equals(ri.activityInfo.packageName)){
    AppItem a=new AppItem();a.label=e.label;a.pkg=ri.activityInfo.packageName;
    a.icon=ri.loadIcon(pm);a.intent=it;return a;
   }
  }
  return null;
 }
 void openEntry(Entry e){AppItem a=resolve(e);if(a!=null)launch(a);}
 void launch(AppItem a){
  prefs().edit().putInt("use_"+a.pkg,prefs().getInt("use_"+a.pkg,0)+1).apply();
  try{Intent it=new Intent(a.intent);it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);startActivity(it);}
  catch(Exception ex){Toast.makeText(this,"打不开 "+a.label,Toast.LENGTH_SHORT).show();}
 }
 void appInfo(AppItem a){
  if(a.pkg==null)return;
  try{startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,Uri.parse("package:"+a.pkg))
   .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));}catch(Exception ignored){}
 }

 // ---- system widgets ----
 void pickWidget(){
  pendingWidgetId=widgetHost.allocateAppWidgetId();
  Intent pick=new Intent(AppWidgetManager.ACTION_APPWIDGET_PICK);
  pick.putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID,pendingWidgetId);
  try{startActivityForResult(pick,2001);}
  catch(Exception e){Toast.makeText(this,"打不开小组件选择器",Toast.LENGTH_SHORT).show();}
 }
 @Override protected void onActivityResult(int req,int res,Intent data){
  super.onActivityResult(req,res,data);
  if(req==2001){ // picked
   if(res!=RESULT_OK){if(pendingWidgetId>0)widgetHost.deleteAppWidgetId(pendingWidgetId);pendingWidgetId=-1;return;}
   int id=data!=null?data.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID,pendingWidgetId):pendingWidgetId;
   pendingWidgetId=id;
   AppWidgetProviderInfo info=widgetMgr.getAppWidgetInfo(id);
   if(info==null)return;
   if(!widgetMgr.bindAppWidgetIdIfAllowed(id,info.provider)){
    Intent bind=new Intent(AppWidgetManager.ACTION_APPWIDGET_BIND);
    bind.putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID,id);
    bind.putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER,info.provider);
    startActivityForResult(bind,2002);return;
   }
   maybeConfigure(id,info);
  }else if(req==2002){ // bind result
   if(res!=RESULT_OK){if(pendingWidgetId>0)widgetHost.deleteAppWidgetId(pendingWidgetId);pendingWidgetId=-1;
    Toast.makeText(this,"未授权绑定小组件",Toast.LENGTH_SHORT).show();return;}
   AppWidgetProviderInfo info=widgetMgr.getAppWidgetInfo(pendingWidgetId);
   if(info!=null)maybeConfigure(pendingWidgetId,info);
  }else if(req==2004){ // wallpaper image
   if(res==RESULT_OK&&data!=null&&data.getData()!=null){
    Uri uri=data.getData();
    try{getContentResolver().takePersistableUriPermission(uri,Intent.FLAG_GRANT_READ_URI_PERMISSION);}
    catch(Exception ignored){}
    prefs().edit().putString("bgImage",uri.toString()).apply();
    bgView.reloadImage();bgView.invalidate();
    if(prefs().getBoolean("syncWallpaper",false))syncSystemWallpaper();
    Toast.makeText(this,"背景图片已设置",Toast.LENGTH_SHORT).show();
   }
  }else if(req==2003){ // configure result
   if(res==RESULT_OK)addWidget(pendingWidgetId);
   else if(pendingWidgetId>0)widgetHost.deleteAppWidgetId(pendingWidgetId);
   pendingWidgetId=-1;
  }
 }
 void maybeConfigure(int id,AppWidgetProviderInfo info){
  if(info.configure!=null){
   Intent cfg=new Intent(AppWidgetManager.ACTION_APPWIDGET_CONFIGURE);
   cfg.setComponent(info.configure);
   cfg.putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID,id);
   try{startActivityForResult(cfg,2003);return;}catch(Exception ignored){}
  }
  addWidget(id);pendingWidgetId=-1;
 }
 void addWidget(int id){
  if(id<=0)return;
  AppWidgetProviderInfo info=widgetMgr.getAppWidgetInfo(id);
  WidgetItem w=new WidgetItem(id);
  if(info!=null){w.w=Math.max(160,info.minWidth);w.h=Math.max(80,info.minHeight);}
  curWidgets().add(w);savePages();renderWidgets();
  Toast.makeText(this,"小组件已添加到第 "+(currentPage+1)+" 页",Toast.LENGTH_SHORT).show();
 }
 void renderWidgets(){
  if(widgetBox==null)return;
  widgetBox.removeAllViews();
  for(final WidgetItem w:curWidgets()){
   AppWidgetProviderInfo info=widgetMgr.getAppWidgetInfo(w.id);
   if(info==null)continue;
   FrameLayout frame=new FrameLayout(this);
   frame.setBackground(cardBg(cardColor(0xFFFFFFFF),24));
   AppWidgetHostView host=widgetHost.createView(this,w.id,info);
   host.setAppWidget(w.id,info);
   try{host.updateAppWidgetSize(null,w.w,w.h,w.w,w.h);}catch(Exception ignored){}
   frame.addView(host,new FrameLayout.LayoutParams(-1,-1));
   if(editMode){
    LinearLayout bar=new LinearLayout(this);bar.setOrientation(LinearLayout.HORIZONTAL);
    bar.setGravity(Gravity.CENTER_VERTICAL);
    bar.setBackground(cardBg(0xE6FFE3EE,16));bar.setPadding(dp(12),dp(4),dp(6),dp(4));
    TextView grip=new TextView(this);grip.setText("⠿ 长按拖动 · 拖到屏幕边缘换页");
    grip.setTextSize(11);grip.setTextColor(0xFFC25E84);
    bar.addView(grip,new LinearLayout.LayoutParams(0,-2,1));
    TextView x=new TextView(this);x.setText("✕");x.setTextSize(13);x.setTextColor(0xFFFFFFFF);
    x.setGravity(Gravity.CENTER);x.setBackground(cardBg(accent(),12));
    x.setLayoutParams(new LinearLayout.LayoutParams(dp(26),dp(26)));
    x.setOnClickListener(v->{curWidgets().remove(w);widgetHost.deleteAppWidgetId(w.id);
     savePages();renderWidgets();Toast.makeText(this,"小组件已删除",Toast.LENGTH_SHORT).show();});
    bar.addView(x);
    FrameLayout.LayoutParams bp=new FrameLayout.LayoutParams(-1,-2);
    bp.gravity=Gravity.TOP;bp.setMargins(dp(6),dp(6),dp(6),0);
    frame.addView(bar,bp);
    bar.setOnLongClickListener(v->{startDrag(v,"widget:"+currentPage+":"+w.id);return true;});
    // resize handle bottom-right
    TextView rz=new TextView(this);rz.setText("⤡");rz.setTextSize(16);rz.setTextColor(accent());
    rz.setGravity(Gravity.CENTER);rz.setBackground(cardBg(0xE6FFFFFF,12));
    FrameLayout.LayoutParams rp=new FrameLayout.LayoutParams(dp(34),dp(34));
    rp.gravity=Gravity.BOTTOM|Gravity.END;rp.setMargins(0,0,dp(4),dp(4));
    frame.addView(rz,rp);
    rz.setOnTouchListener(new View.OnTouchListener(){
     float sx,sy;int sw,sh;
     public boolean onTouch(View v,MotionEvent e){
      if(e.getAction()==MotionEvent.ACTION_DOWN){sx=e.getRawX();sy=e.getRawY();sw=w.w;sh=w.h;return true;}
      if(e.getAction()==MotionEvent.ACTION_MOVE){
       float d=getResources().getDisplayMetrics().density;
       w.w=Math.max(140,sw+(int)((e.getRawX()-sx)/d));
       w.h=Math.max(70,sh+(int)((e.getRawY()-sy)/d));
       frame.setLayoutParams(new LinearLayout.LayoutParams(-1,dp(w.h)));
       return true;
      }
      if(e.getAction()==MotionEvent.ACTION_UP){
       try{host.updateAppWidgetSize(null,w.w,w.h,w.w,w.h);}catch(Exception ignored){}
       savePages();return true;
      }
      return false;
     }});
   }
   frame.setOnDragListener((v,ev)->{
    if(ev.getAction()==DragEvent.ACTION_DROP){
     String data=String.valueOf(ev.getClipData().getItemAt(0).getText());
     String[] parts=data.split(":",3);
     if("widget".equals(parts[0])&&parts.length==3){
      int fromPage=Integer.parseInt(parts[1]);int wid=Integer.parseInt(parts[2]);
      WidgetItem moved=takeWidget(fromPage,wid);
      if(moved!=null){int at=curWidgets().indexOf(w);curWidgets().add(Math.max(0,at),moved);
       savePages();renderWidgets();}
     }
    }
    return true;
   });
   LinearLayout.LayoutParams fp=new LinearLayout.LayoutParams(-1,dp(w.h));
   fp.setMargins(0,dp(14),0,0);
   widgetBox.addView(frame,fp);
  }
 }
 WidgetItem takeWidget(int fromPage,int wid){
  if(fromPage<0||fromPage>=pages.size())return null;
  for(WidgetItem w:pages.get(fromPage).widgets)
   if(w.id==wid){pages.get(fromPage).widgets.remove(w);return w;}
  return null;
 }
 void handleWidgetDrop(DragEvent ev){
  String data=String.valueOf(ev.getClipData().getItemAt(0).getText());
  String[] parts=data.split(":",3);
  if(!"widget".equals(parts[0])||parts.length!=3)return;
  WidgetItem moved=takeWidget(Integer.parseInt(parts[1]),Integer.parseInt(parts[2]));
  if(moved!=null){curWidgets().add(moved);savePages();renderWidgets();
   Toast.makeText(this,"小组件已移到第 "+(currentPage+1)+" 页",Toast.LENGTH_SHORT).show();}
 }
 // ---- drawer ----
 LinearLayout buildDrawer(){
  LinearLayout col=new LinearLayout(this);col.setOrientation(LinearLayout.VERTICAL);
  col.setBackgroundColor(withAlpha(0xFFFFF3F6,alphaPct("alphaBg",100)));
  col.setPadding(dp(20),dp(52),dp(20),dp(16));
  LinearLayout head=new LinearLayout(this);head.setOrientation(LinearLayout.HORIZONTAL);
  head.setGravity(Gravity.CENTER_VERTICAL);
  searchEt=new EditText(this);searchEt.setHint("搜索应用");searchEt.setSingleLine(true);
  searchEt.setBackground(cardBg(0xFFFFFFFF,24));searchEt.setPadding(dp(18),dp(12),dp(18),dp(12));
  searchEt.setTextColor(ink());searchEt.setHintTextColor(sub());
  searchEt.addTextChangedListener(new TextWatcher(){
   public void beforeTextChanged(CharSequence s,int a,int b,int c){}
   public void onTextChanged(CharSequence s,int a,int b,int c){filterApps(s.toString());}
   public void afterTextChanged(Editable s){}
  });
  head.addView(searchEt,new LinearLayout.LayoutParams(0,-2,1));
  TextView setBtn=new TextView(this);setBtn.setText("⚙");setBtn.setTextSize(20);
  setBtn.setTextColor(accent());setBtn.setGravity(Gravity.CENTER);
  setBtn.setBackground(cardBg(0xFFFFFFFF,20));
  LinearLayout.LayoutParams sbP=new LinearLayout.LayoutParams(dp(48),dp(48));sbP.setMargins(dp(10),0,0,0);
  setBtn.setLayoutParams(sbP);
  setBtn.setOnClickListener(v->drawerSettings());
  head.addView(setBtn);
  col.addView(head);
  ScrollView sv=new ScrollView(this);sv.setFillViewport(true);drawerScroll=sv;
  drawerGrid=new GridLayout(this);
  drawerGrid.setPadding(0,dp(14),0,dp(20));
  sv.addView(drawerGrid,new ScrollView.LayoutParams(-1,-2));
  col.addView(sv,new LinearLayout.LayoutParams(-1,0,1));
  return col;
 }
 int drawerCols(){return prefs().getInt("drawerCols",4);}
 int drawerIconDp(){return prefs().getInt("drawerIcon",54);}
 boolean showHidden(){return prefs().getBoolean("showHidden",false);}
 java.util.Set<String> hiddenSet(){
  java.util.Set<String> set=new HashSet<>();
  String h=prefs().getString("hiddenApps","");
  if(!h.isEmpty())for(String x:h.split(","))set.add(x);
  return set;
 }
 void saveHidden(java.util.Set<String> set){
  StringBuilder sb=new StringBuilder();
  for(String x:set){if(sb.length()>0)sb.append(',');sb.append(x);}
  prefs().edit().putString("hiddenApps",sb.toString()).apply();
 }
 void drawerSettings(){
  LinearLayout box=new LinearLayout(this);box.setOrientation(LinearLayout.VERTICAL);
  box.setPadding(dp(20),dp(8),dp(20),dp(8));
  TextView colLb=new TextView(this);colLb.setText("列数  "+drawerCols());
  colLb.setTextColor(ink());colLb.setTextSize(14);box.addView(colLb);
  SeekBar colSb=new SeekBar(this);colSb.setMax(3);colSb.setProgress(drawerCols()-3);
  colSb.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){
   public void onProgressChanged(SeekBar b,int v,boolean u){
    colLb.setText("列数  "+(v+3));
    if(u){prefs().edit().putInt("drawerCols",v+3).apply();filterApps(searchEt.getText().toString());}
   }
   public void onStartTrackingTouch(SeekBar b){}
   public void onStopTrackingTouch(SeekBar b){}
  });
  box.addView(colSb);
  TextView iconLb=new TextView(this);iconLb.setText("图标大小  "+drawerIconDp());
  iconLb.setTextColor(ink());iconLb.setTextSize(14);box.addView(iconLb);
  SeekBar iconSb=new SeekBar(this);iconSb.setMax(32);iconSb.setProgress(drawerIconDp()-40);
  iconSb.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){
   public void onProgressChanged(SeekBar b,int v,boolean u){
    iconLb.setText("图标大小  "+(v+40));
    if(u){prefs().edit().putInt("drawerIcon",v+40).apply();filterApps(searchEt.getText().toString());}
   }
   public void onStartTrackingTouch(SeekBar b){}
   public void onStopTrackingTouch(SeekBar b){}
  });
  box.addView(iconSb);
  TextView sortLb=new TextView(this);sortLb.setText("排序");sortLb.setTextColor(ink());
  sortLb.setTextSize(14);sortLb.setPadding(0,dp(10),0,dp(6));box.addView(sortLb);
  LinearLayout sortRow=new LinearLayout(this);sortRow.setOrientation(LinearLayout.HORIZONTAL);
  String[] sorts={"名称","最近安装","常用"};
  for(int i=0;i<sorts.length;i++){
   final int idx=i;
   TextView t=new TextView(this);t.setText(sorts[i]);t.setTextSize(13);t.setGravity(Gravity.CENTER);
   boolean sel=prefs().getInt("drawerSort",0)==i;
   t.setTextColor(sel?0xFFFFFFFF:0xFFC25E84);
   t.setBackground(cardBg(sel?accent():0xFFFFE3EE,16));
   t.setPadding(dp(8),dp(8),dp(8),dp(8));
   LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,-2,1);lp.setMargins(dp(3),0,dp(3),0);
   t.setLayoutParams(lp);
   t.setOnClickListener(v->{prefs().edit().putInt("drawerSort",idx).apply();
    filterApps(searchEt.getText().toString());
    Toast.makeText(this,"排序："+sorts[idx],Toast.LENGTH_SHORT).show();});
   sortRow.addView(t);
  }
  box.addView(sortRow);
  LinearLayout hideRow=new LinearLayout(this);hideRow.setOrientation(LinearLayout.HORIZONTAL);
  hideRow.setGravity(Gravity.CENTER_VERTICAL);hideRow.setPadding(0,dp(14),0,0);
  TextView hideLb=new TextView(this);hideLb.setText("显示隐藏的应用");hideLb.setTextColor(ink());
  hideLb.setTextSize(14);
  hideRow.addView(hideLb,new LinearLayout.LayoutParams(0,-2,1));
  Switch sw=new Switch(this);sw.setChecked(showHidden());
  sw.setOnCheckedChangeListener((b,checked)->{
   prefs().edit().putBoolean("showHidden",checked).apply();
   filterApps(searchEt.getText().toString());});
  hideRow.addView(sw);
  box.addView(hideRow);
  TextView tip=new TextView(this);tip.setText("长按应用可隐藏/取消隐藏、加到桌面");
  tip.setTextSize(12);tip.setTextColor(sub());tip.setPadding(0,dp(10),0,0);box.addView(tip);
  new AlertDialog.Builder(this).setTitle("抽屉设置").setView(box)
   .setPositiveButton("完成",null).show();
 }
 void drawerLongPress(AppItem a){
  boolean hidden=hiddenSet().contains(a.pkg);
  String[] items={hidden?"取消隐藏":"隐藏应用","添加到桌面","应用信息"};
  new AlertDialog.Builder(this).setTitle(a.label).setItems(items,(d,w)->{
   if(w==0){
    java.util.Set<String> set=hiddenSet();
    if(hidden)set.remove(a.pkg);else set.add(a.pkg);
    saveHidden(set);filterApps(searchEt.getText().toString());
    Toast.makeText(this,hidden?"已取消隐藏":"已隐藏 "+a.label,Toast.LENGTH_SHORT).show();
   }else if(w==1){
    if(curApps().contains(a.pkg))Toast.makeText(this,a.label+" 已在桌面",Toast.LENGTH_SHORT).show();
    else{curApps().add(a.pkg);savePages();renderGrid();
     Toast.makeText(this,"已添加 "+a.label,Toast.LENGTH_SHORT).show();}
   }else appInfo(a);
  }).show();
 }
 void loadAllApps(){
  allApps.clear();
  Intent q=new Intent(Intent.ACTION_MAIN);q.addCategory(Intent.CATEGORY_LAUNCHER);
  for(ResolveInfo ri:pm.queryIntentActivities(q,0)){
   String pkg=ri.activityInfo.packageName;
   if(getPackageName().equals(pkg))continue;
   boolean dup=false;for(AppItem a:allApps)if(pkg.equals(a.pkg)){dup=true;break;}
   if(dup)continue;
   AppItem a=new AppItem();a.pkg=pkg;a.label=String.valueOf(ri.loadLabel(pm));a.icon=ri.loadIcon(pm);
   a.intent=new Intent(Intent.ACTION_MAIN);a.intent.addCategory(Intent.CATEGORY_LAUNCHER);
   a.intent.setComponent(new ComponentName(pkg,ri.activityInfo.name));
   try{a.installTime=pm.getPackageInfo(pkg,0).firstInstallTime;}catch(Exception ignored){}
   allApps.add(a);
  }
 }
 void filterApps(String s){
  shownApps.clear();String q=s.trim().toLowerCase();
  java.util.Set<String> hidden=hiddenSet();
  for(AppItem a:allApps){
   if(hidden.contains(a.pkg)&&!showHidden())continue;
   if(q.isEmpty()||a.label.toLowerCase().contains(q))shownApps.add(a);
  }
  int sort=prefs().getInt("drawerSort",0);
  if(sort==1)Collections.sort(shownApps,(x,y)->Long.compare(y.installTime,x.installTime));
  else if(sort==2)Collections.sort(shownApps,(x,y)->
   Integer.compare(prefs().getInt("use_"+y.pkg,0),prefs().getInt("use_"+x.pkg,0)));
  else Collections.sort(shownApps,(x,y)->x.label.compareTo(y.label));
  if(drawerGrid==null)return;
  drawerGrid.removeAllViews();
  int cols=drawerCols();drawerGrid.setColumnCount(cols);
  int screenW=getResources().getDisplayMetrics().widthPixels;
  int cellW=(screenW-dp(40))/cols;
  for(AppItem a:shownApps){
   FrameLayout wrap=new FrameLayout(this);
   View cell=appCell(a,drawerIconDp());
   if(hidden.contains(a.pkg))cell.setAlpha(0.35f);
   wrap.addView(cell,new FrameLayout.LayoutParams(-1,-2));
   cell.setOnClickListener(v->{
    boolean wasAdd=addMode;int target=addTargetFolder;closeDrawer();
    if(wasAdd){
     if(target>=0&&target<curFolders().size()){
      Folder f=curFolders().get(target);
      if(!f.pkgs.contains(a.pkg)){f.pkgs.add(a.pkg);savePages();renderFolders();}
      Toast.makeText(this,"已放进「"+f.name+"」",Toast.LENGTH_SHORT).show();
     }else if(curApps().contains(a.pkg))
      Toast.makeText(this,a.label+" 已在桌面",Toast.LENGTH_SHORT).show();
     else{curApps().add(a.pkg);savePages();renderGrid();
      Toast.makeText(this,"已添加 "+a.label,Toast.LENGTH_SHORT).show();}
    }else launch(a);
   });
   cell.setOnLongClickListener(v->{drawerLongPress(a);return true;});
   GridLayout.LayoutParams lp=new GridLayout.LayoutParams();
   lp.width=cellW;lp.height=GridLayout.LayoutParams.WRAP_CONTENT;
   lp.setMargins(0,dp(8),0,dp(8));
   drawerGrid.addView(wrap,lp);
  }
 }
 void openDrawer(){
  if(allApps.isEmpty())loadAllApps();
  searchEt.setText("");filterApps("");
  drawerView.setVisibility(View.VISIBLE);
 }
 void closeDrawer(){drawerView.setVisibility(View.GONE);addMode=false;addTargetFolder=-1;}

 // ---- clock / calendar ----
 void tick(){
  Calendar c=Calendar.getInstance();Date now=c.getTime();
  int hh=c.get(Calendar.HOUR_OF_DAY);
  if(!prefs().getBoolean("clock24",true)){hh=hh%12;if(hh==0)hh=12;}
  clockTv.setText(String.format(Locale.CHINA,"%02d:%02d",hh,c.get(Calendar.MINUTE)));
  String fest=Cal.festival(now);
  dateTv.setText((c.get(Calendar.MONTH)+1)+"月"+c.get(Calendar.DATE)+"日 "+Cal.WEEK[c.get(Calendar.DAY_OF_WEEK)-1]
   +"\n农历"+Cal.lunarFull(now)+(fest!=null?" · "+fest:""));
  // next festival
  String next=null;int days=0;
  for(int i=0;i<120;i++){
   Calendar t=(Calendar)c.clone();t.add(Calendar.DATE,i);
   String f=Cal.festival(t.getTime());
   if(f!=null){next=f;days=i;break;}
  }
  calTv.setText("📅 "+(days==0?"今天 "+next:next+" 还有 "+days+" 天"));
  handler.removeCallbacksAndMessages(null);
  long remain=60000-(System.currentTimeMillis()%60000)+200;
  handler.postDelayed(this::tick,remain);
 }
 void openCalendar(){
  AppItem a=resolve(new Entry("日历","com.xlm.calendar",null));
  if(a!=null){launch(a);return;}
  StringBuilder sb=new StringBuilder();Calendar c=Calendar.getInstance();int found=0;
  for(int i=0;i<180&&found<8;i++){
   Calendar t=(Calendar)c.clone();t.add(Calendar.DATE,i);
   String f=Cal.festival(t.getTime());
   if(f!=null){sb.append(t.get(Calendar.MONTH)+1).append("月").append(t.get(Calendar.DATE))
    .append("日 ").append(f).append(i==0?"（今天）":"（还有"+i+"天）").append("\n");found++;}
  }
  new AlertDialog.Builder(this).setTitle("近期节日").setMessage(sb.toString().trim())
   .setPositiveButton("好",null).show();
 }

 // ---- weather ----
 SharedPreferences prefs(){return getSharedPreferences("launcher",MODE_PRIVATE);}
 void fetchWeather(){
  // cached weather first, no polling
  String cached=prefs().getString("weatherCache","");
  if(!cached.isEmpty()&&weatherTv!=null){
   String[] cp=cached.split("\\|",3);
   if(cp.length==3){weatherIconTv.setText(cp[0]);weatherTv.setText(cp[1]);weatherSubTv.setText(cp[2]);}
  }
  lastWeather=System.currentTimeMillis();
  final String city=prefs().getString("city","罗甸县");
  final double lat=Double.parseDouble(prefs().getString("lat","25.43"));
  final double lon=Double.parseDouble(prefs().getString("lon","106.75"));
  new Thread(()->{
   try{
    String url="https://api.open-meteo.com/v1/forecast?latitude="+lat+"&longitude="+lon
     +"&current=temperature_2m,weather_code&timezone=Asia%2FShanghai";
    String s=httpGet(url);
    String cur=s.substring(Math.max(0,s.indexOf("\"current\":{")));double temp=numAfter(cur,"\"temperature_2m\":");
    int code=(int)numAfter(cur,"\"weather_code\":");
    String wn=weatherName(code);int sp2=wn.indexOf(' ');
    String icon=sp2>0?wn.substring(0,sp2):"⛅";
    String cond=sp2>0?wn.substring(sp2+1):wn;
    String tempStr=Math.round(temp)+"°C";String subStr=city+" · "+cond;
    prefs().edit().putString("weatherCache",icon+"|"+tempStr+"|"+subStr).apply();
    handler.post(()->{weatherIconTv.setText(icon);
     weatherTv.setText(tempStr);weatherSubTv.setText(subStr);});
   }catch(Exception e){
    handler.post(()->weatherSubTv.setText(city+" · 获取失败，点我重试"));
   }
  }).start();
 }
 String weatherName(int c){
  if(c==0)return "☀️ 晴";if(c<=2)return "⛅ 多云";if(c==3)return "☁️ 阴";
  if(c==45||c==48)return "🌫️ 雾";if(c>=51&&c<=57)return "🌦️ 毛毛雨";
  if(c>=61&&c<=67)return "🌧️ 雨";if(c>=71&&c<=77)return "🌨️ 雪";
  if(c>=80&&c<=82)return "🌧️ 阵雨";if(c>=95)return "⛈️ 雷雨";return "天气";
 }
 void changeCity(){
  EditText et=new EditText(this);et.setHint("输入城市名，如 罗甸县");et.setSingleLine(true);
  new AlertDialog.Builder(this).setTitle("天气城市").setView(et)
   .setPositiveButton("保存",(d,w)->{
    String name=et.getText().toString().trim();if(name.isEmpty())return;
    new Thread(()->{
     try{
      String s=httpGet("https://geocoding-api.open-meteo.com/v1/search?count=1&language=zh&name="
       +URLEncoder.encode(name,"UTF-8"));
      double la=numAfter(s,"\"latitude\":");double lo=numAfter(s,"\"longitude\":");
      if(Double.isNaN(la))throw new Exception("not found");
      prefs().edit().putString("city",name).putString("lat",String.valueOf(la))
       .putString("lon",String.valueOf(lo)).apply();
      handler.post(this::fetchWeather);
     }catch(Exception e){
      handler.post(()->Toast.makeText(this,"找不到这个城市",Toast.LENGTH_SHORT).show());
     }
    }).start();
   }).setNegativeButton("取消",null).show();
 }
 String httpGet(String url)throws Exception{
  HttpURLConnection conn=(HttpURLConnection)new URL(url).openConnection();
  conn.setConnectTimeout(8000);conn.setReadTimeout(8000);
  try(InputStream in=conn.getInputStream()){
   ByteArrayOutputStream out=new ByteArrayOutputStream();byte[] buf=new byte[4096];int n;
   while((n=in.read(buf))>0)out.write(buf,0,n);
   return out.toString("UTF-8");
  }finally{conn.disconnect();}
 }
 double numAfter(String s,String key){
  int i=s.indexOf(key);if(i<0)return Double.NaN;i+=key.length();
  int j=i;while(j<s.length()&&"-0123456789.".indexOf(s.charAt(j))>=0)j++;
  try{return Double.parseDouble(s.substring(i,j));}catch(Exception e){return Double.NaN;}
 }

 // ---- cream pink-purple background with hearts ----
 class BgView extends View{
  Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);Random rnd=new Random(7);
  float[] hx=new float[26],hy=new float[26],hs=new float[26];
  Bitmap bgBitmap=null;String loadedUri=null;
  BgView(Context c){super(c);for(int i=0;i<26;i++){hx[i]=rnd.nextFloat();hy[i]=rnd.nextFloat();hs[i]=5+rnd.nextFloat()*9;}}
  void reloadImage(){loadedUri=null;if(bgBitmap!=null){bgBitmap.recycle();bgBitmap=null;}}
  void ensureImage(){
   String uri=prefs().getString("bgImage",null);
   if(uri==null||uri.equals(loadedUri))return;
   loadedUri=uri;
   try{
    BitmapFactory.Options o=new BitmapFactory.Options();o.inSampleSize=2;
    try(InputStream in=getContentResolver().openInputStream(Uri.parse(uri))){
     bgBitmap=BitmapFactory.decodeStream(in,null,o);
    }
   }catch(Exception e){bgBitmap=null;}
  }
  @Override protected void onDraw(Canvas cv){
   int w=getWidth(),h=getHeight();
   int a=alphaPct("alphaBg",100)*255/100;
   ensureImage();
   if(bgBitmap!=null){
    float scale=Math.max((float)w/bgBitmap.getWidth(),(float)h/bgBitmap.getHeight());
    float dw=bgBitmap.getWidth()*scale,dh=bgBitmap.getHeight()*scale;
    p.setAlpha(a);
    cv.drawBitmap(bgBitmap,null,new RectF((w-dw)/2,(h-dh)/2,(w+dw)/2,(h+dh)/2),p);
    p.setAlpha(255);
    return;
   }
   p.setShader(new LinearGradient(0,0,w,h,
    new int[]{baseColor(),themeColor(2),themeColor(3)},null,Shader.TileMode.CLAMP));
   p.setStyle(Paint.Style.FILL);p.setAlpha(a);cv.drawRect(0,0,w,h,p);p.setShader(null);p.setAlpha(255);
   if(powerSaver())return; // 省电：不画装饰
   int acc=accent();
   p.setColor(withAlpha(acc,18));cv.drawCircle(w*0.82f,h*0.10f,w*0.52f,p);
   p.setColor(withAlpha(acc,14));cv.drawCircle(w*0.95f,h*0.72f,w*0.55f,p);
   p.setColor(withAlpha(acc,10));cv.drawCircle(w*0.05f,h*0.45f,w*0.38f,p);
   int theme=themeIdx();
   if(theme==4)return; // 极简白无装饰
   for(int i=0;i<26;i++){
    p.setColor(withAlpha(acc,theme==2?70:36));
    if(theme==0||theme==6)heart(cv,hx[i]*w,hy[i]*h,hs[i]);
    else if(theme==3){ // 星轨：星点+轨道
     cv.drawCircle(hx[i]*w,hy[i]*h,hs[i]*0.28f,p);
    }else cv.drawCircle(hx[i]*w,hy[i]*h,hs[i]*0.45f,p);
   }
   if(theme==3){
    p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(2);
    p.setColor(withAlpha(acc,60));
    cv.drawCircle(w*0.5f,h*0.30f,w*0.34f,p);
    cv.drawCircle(w*0.5f,h*0.30f,w*0.44f,p);
    p.setStyle(Paint.Style.FILL);
   }
  }
  void heart(Canvas cv,float cx,float cy,float s){
   Path path=new Path();
   path.moveTo(cx,cy+s*0.9f);
   path.cubicTo(cx-s*1.4f,cy+s*0.1f,cx-s*0.9f,cy-s*1.1f,cx,cy-s*0.35f);
   path.cubicTo(cx+s*0.9f,cy-s*1.1f,cx+s*1.4f,cy+s*0.1f,cx,cy+s*0.9f);
   path.close();cv.drawPath(path,p);
  }
 }
}
