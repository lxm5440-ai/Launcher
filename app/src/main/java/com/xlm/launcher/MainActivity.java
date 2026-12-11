package com.xlm.launcher;
import android.app.*;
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
 static final int INK=0xFF33415C, SUB=0xFF6B7690, ACCENT=0xFFE07856;
 PackageManager pm; Handler handler=new Handler(Looper.getMainLooper());
 TextView clockTv,dateTv,weatherTv,calTv;
 LinearLayout homeView,drawerView; ListView drawerList; EditText searchEt;
 List<AppItem> allApps=new ArrayList<>(), shownApps=new ArrayList<>();
 long lastWeather=0; float downY; long downT;

 static class AppItem{String label,pkg;Drawable icon;Intent intent;}
 static class Entry{String label,pkg,action;Entry(String l,String p,String a){label=l;pkg=p;action=a;}}

 int dp(int v){return (int)(v*getResources().getDisplayMetrics().density+0.5f);}
 GradientDrawable cardBg(int color,float r){GradientDrawable g=new GradientDrawable();g.setColor(color);g.setCornerRadius(dp((int)r));return g;}

 @Override protected void onCreate(Bundle b){
  super.onCreate(b); pm=getPackageManager();
  getWindow().setFlags(WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS);
  FrameLayout root=new FrameLayout(this);
  root.addView(new BgView(this),new FrameLayout.LayoutParams(-1,-1));
  homeView=buildHome();
  root.addView(homeView,new FrameLayout.LayoutParams(-1,-1));
  drawerView=buildDrawer(); drawerView.setVisibility(View.GONE);
  root.addView(drawerView,new FrameLayout.LayoutParams(-1,-1));
  setContentView(root);
  tick(); fetchWeather();
 }
 @Override protected void onResume(){super.onResume();tick();if(System.currentTimeMillis()-lastWeather>30*60*1000)fetchWeather();}
 @Override protected void onNewIntent(Intent i){super.onNewIntent(i);closeDrawer();}
 @Override public void onBackPressed(){if(drawerView.getVisibility()==View.VISIBLE)closeDrawer();}
 @Override public boolean dispatchTouchEvent(MotionEvent e){
  if(e.getAction()==MotionEvent.ACTION_DOWN){downY=e.getY();downT=System.currentTimeMillis();}
  if(e.getAction()==MotionEvent.ACTION_UP&&System.currentTimeMillis()-downT<600){
   float dy=e.getY()-downY;
   if(dy<-dp(90)&&drawerView.getVisibility()!=View.VISIBLE)openDrawer();
   else if(dy>dp(90)&&drawerView.getVisibility()==View.VISIBLE)closeDrawer();
  }
  return super.dispatchTouchEvent(e);
 }

 LinearLayout buildHome(){
  LinearLayout col=new LinearLayout(this);col.setOrientation(LinearLayout.VERTICAL);
  col.setPadding(dp(20),dp(52),dp(20),dp(16));
  clockTv=new TextView(this);clockTv.setTextSize(64);clockTv.setTextColor(INK);
  clockTv.setTypeface(Typeface.create("sans-serif-light",Typeface.NORMAL));clockTv.setGravity(Gravity.CENTER);
  clockTv.setOnClickListener(v->openEntry(new Entry("时钟","com.sec.android.app.clockpackage",AlarmClock.ACTION_SHOW_ALARMS)));
  col.addView(clockTv);
  dateTv=new TextView(this);dateTv.setTextSize(15);dateTv.setTextColor(SUB);dateTv.setGravity(Gravity.CENTER);
  col.addView(dateTv);
  // weather + calendar cards
  LinearLayout cards=new LinearLayout(this);cards.setOrientation(LinearLayout.HORIZONTAL);
  LinearLayout.LayoutParams cp=new LinearLayout.LayoutParams(0,-2,1);cp.setMargins(0,dp(18),dp(6),0);
  LinearLayout.LayoutParams cp2=new LinearLayout.LayoutParams(0,-2,1);cp2.setMargins(dp(6),dp(18),0,0);
  weatherTv=cardText("天气加载中…");
  LinearLayout wcard=card(weatherTv);wcard.setOnClickListener(v->fetchWeather());
  wcard.setOnLongClickListener(v->{changeCity();return true;});
  cards.addView(wcard,cp);
  calTv=cardText("");
  LinearLayout ccard=card(calTv);ccard.setOnClickListener(v->openCalendar());
  cards.addView(ccard,cp2);
  col.addView(cards);
  // common apps grid
  List<AppItem> apps=commonApps();
  for(int i=0;i<apps.size();i+=4){
   LinearLayout row=new LinearLayout(this);row.setOrientation(LinearLayout.HORIZONTAL);
   row.setPadding(0,dp(14),0,0);
   for(int j=i;j<Math.min(i+4,apps.size());j++)
    row.addView(appCell(apps.get(j),52),new LinearLayout.LayoutParams(0,-2,1));
   for(int j=apps.size();j<i+4&&j<apps.size()+4;j++)
    if(j>=apps.size())row.addView(new View(this),new LinearLayout.LayoutParams(0,1,1));
   col.addView(row);
  }
  View spacer=new View(this);col.addView(spacer,new LinearLayout.LayoutParams(-1,0,1));
  TextView hint=new TextView(this);hint.setText("上滑打开全部应用");hint.setTextSize(12);
  hint.setTextColor(SUB);hint.setGravity(Gravity.CENTER);hint.setPadding(0,0,0,dp(8));
  col.addView(hint);
  // dock
  LinearLayout dock=new LinearLayout(this);dock.setOrientation(LinearLayout.HORIZONTAL);
  dock.setBackground(cardBg(0xCCFFFFFF,28));dock.setPadding(dp(10),dp(10),dp(10),dp(6));
  List<AppItem> dockApps=new ArrayList<>();
  addIf(dockApps,new Entry("电话","com.samsung.android.dialer",Intent.ACTION_DIAL));
  addIf(dockApps,new Entry("信息","com.samsung.android.messaging",Intent.ACTION_SENDTO));
  for(AppItem a:dockApps)dock.addView(appCell(a,50),new LinearLayout.LayoutParams(0,-2,1));
  // all-apps button
  LinearLayout all=new LinearLayout(this);all.setOrientation(LinearLayout.VERTICAL);all.setGravity(Gravity.CENTER);
  TextView dots=new TextView(this);dots.setText("⠿");dots.setTextSize(30);dots.setTextColor(INK);dots.setGravity(Gravity.CENTER);
  dots.setLayoutParams(new LinearLayout.LayoutParams(dp(50),dp(50)));
  TextView allLb=new TextView(this);allLb.setText("全部");allLb.setTextSize(11);allLb.setTextColor(INK);allLb.setGravity(Gravity.CENTER);
  all.addView(dots);all.addView(allLb);all.setOnClickListener(v->openDrawer());
  dock.addView(all,new LinearLayout.LayoutParams(0,-2,1));
  List<AppItem> dock2=new ArrayList<>();
  addIf(dock2,new Entry("浏览器","com.sec.android.app.sbrowser",Intent.ACTION_VIEW));
  addIf(dock2,new Entry("相机","com.sec.android.app.camera",MediaStore.ACTION_IMAGE_CAPTURE));
  for(AppItem a:dock2)dock.addView(appCell(a,50),new LinearLayout.LayoutParams(0,-2,1));
  col.addView(dock);
  return col;
 }
 TextView cardText(String s){TextView t=new TextView(this);t.setText(s);t.setTextSize(15);t.setTextColor(INK);t.setLineSpacing(dp(4),1);return t;}
 LinearLayout card(TextView inner){
  LinearLayout c=new LinearLayout(this);c.setOrientation(LinearLayout.VERTICAL);
  c.setBackground(cardBg(0xB3FFFFFF,20));c.setPadding(dp(16),dp(14),dp(16),dp(14));
  c.addView(inner);return c;
 }
 View appCell(AppItem a,int iconDp){
  LinearLayout cell=new LinearLayout(this);cell.setOrientation(LinearLayout.VERTICAL);cell.setGravity(Gravity.CENTER);
  ImageView iv=new ImageView(this);iv.setImageDrawable(a.icon);
  iv.setLayoutParams(new LinearLayout.LayoutParams(dp(iconDp),dp(iconDp)));
  TextView lb=new TextView(this);lb.setText(a.label);lb.setTextSize(11);lb.setTextColor(INK);
  lb.setGravity(Gravity.CENTER);lb.setMaxLines(1);lb.setEllipsize(TextUtils.TruncateAt.END);
  lb.setPadding(dp(2),dp(4),dp(2),0);
  cell.addView(iv);cell.addView(lb);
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
  try{Intent it=new Intent(a.intent);it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);startActivity(it);}
  catch(Exception ex){Toast.makeText(this,"打不开 "+a.label,Toast.LENGTH_SHORT).show();}
 }
 void appInfo(AppItem a){
  if(a.pkg==null)return;
  try{startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,Uri.parse("package:"+a.pkg))
   .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));}catch(Exception ignored){}
 }

 // ---- drawer ----
 LinearLayout buildDrawer(){
  LinearLayout col=new LinearLayout(this);col.setOrientation(LinearLayout.VERTICAL);
  col.setBackgroundColor(0xF2F0F4FA);col.setPadding(dp(20),dp(52),dp(20),dp(16));
  searchEt=new EditText(this);searchEt.setHint("搜索应用");searchEt.setSingleLine(true);
  searchEt.setBackground(cardBg(0xFFFFFFFF,24));searchEt.setPadding(dp(18),dp(12),dp(18),dp(12));
  searchEt.setTextColor(INK);searchEt.setHintTextColor(SUB);
  searchEt.addTextChangedListener(new TextWatcher(){
   public void beforeTextChanged(CharSequence s,int a,int b,int c){}
   public void onTextChanged(CharSequence s,int a,int b,int c){filterApps(s.toString());}
   public void afterTextChanged(Editable s){}
  });
  col.addView(searchEt);
  drawerList=new ListView(this);drawerList.setDivider(null);
  drawerList.setAdapter(new BaseAdapter(){
   public int getCount(){return shownApps.size();}
   public Object getItem(int i){return shownApps.get(i);}
   public long getItemId(int i){return i;}
   public View getView(int i,View cv,ViewGroup parent){
    AppItem a=shownApps.get(i);
    LinearLayout row=new LinearLayout(MainActivity.this);row.setOrientation(LinearLayout.HORIZONTAL);
    row.setGravity(Gravity.CENTER_VERTICAL);row.setPadding(dp(6),dp(8),dp(6),dp(8));
    ImageView iv=new ImageView(MainActivity.this);iv.setImageDrawable(a.icon);
    iv.setLayoutParams(new LinearLayout.LayoutParams(dp(44),dp(44)));
    TextView lb=new TextView(MainActivity.this);lb.setText(a.label);lb.setTextSize(16);lb.setTextColor(INK);
    lb.setPadding(dp(14),0,0,0);
    row.addView(iv);row.addView(lb);return row;
   }
  });
  drawerList.setOnItemClickListener((p,v,i,id)->{closeDrawer();launch(shownApps.get(i));});
  drawerList.setOnItemLongClickListener((p,v,i,id)->{appInfo(shownApps.get(i));return true;});
  col.addView(drawerList,new LinearLayout.LayoutParams(-1,0,1));
  return col;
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
   allApps.add(a);
  }
  Collections.sort(allApps,(x,y)->x.label.compareTo(y.label));
 }
 void filterApps(String s){
  shownApps.clear();String q=s.trim().toLowerCase();
  for(AppItem a:allApps)if(q.isEmpty()||a.label.toLowerCase().contains(q))shownApps.add(a);
  ((BaseAdapter)drawerList.getAdapter()).notifyDataSetChanged();
 }
 void openDrawer(){
  if(allApps.isEmpty())loadAllApps();
  searchEt.setText("");filterApps("");
  drawerView.setVisibility(View.VISIBLE);
 }
 void closeDrawer(){drawerView.setVisibility(View.GONE);}

 // ---- clock / calendar ----
 void tick(){
  Calendar c=Calendar.getInstance();Date now=c.getTime();
  clockTv.setText(String.format(Locale.CHINA,"%02d:%02d",c.get(Calendar.HOUR_OF_DAY),c.get(Calendar.MINUTE)));
  String fest=Cal.festival(now);
  dateTv.setText((c.get(Calendar.MONTH)+1)+"月"+c.get(Calendar.DATE)+"日 "+Cal.WEEK[c.get(Calendar.DAY_OF_WEEK)-1]
   +" · 农历"+Cal.lunarFull(now)+(fest!=null?" · "+fest:""));
  // next festival
  String next=null;int days=0;
  for(int i=0;i<120;i++){
   Calendar t=(Calendar)c.clone();t.add(Calendar.DATE,i);
   String f=Cal.festival(t.getTime());
   if(f!=null){next=f;days=i;break;}
  }
  calTv.setText("📅 日历\n"+(days==0?"今天 "+next:next+" 还有 "+days+" 天"));
  handler.removeCallbacksAndMessages(null);
  handler.postDelayed(this::tick,10000);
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
  lastWeather=System.currentTimeMillis();
  final String city=prefs().getString("city","罗甸县");
  final double lat=Double.parseDouble(prefs().getString("lat","25.43"));
  final double lon=Double.parseDouble(prefs().getString("lon","106.75"));
  new Thread(()->{
   try{
    String url="https://api.open-meteo.com/v1/forecast?latitude="+lat+"&longitude="+lon
     +"&current=temperature_2m,weather_code&timezone=Asia%2FShanghai";
    String s=httpGet(url);
    double temp=numAfter(s,"\"temperature_2m\":");
    int code=(int)numAfter(s,"\"weather_code\":");
    String txt="📍 "+city+"\n"+Math.round(temp)+"° "+weatherName(code);
    handler.post(()->weatherTv.setText(txt));
   }catch(Exception e){
    handler.post(()->weatherTv.setText("📍 "+city+"\n天气获取失败，点我重试"));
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

 // ---- star-orbit background ----
 class BgView extends View{
  Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);Random rnd=new Random(42);
  float[] sx=new float[70],sy=new float[70],sr=new float[70];
  BgView(Context c){super(c);for(int i=0;i<70;i++){sx[i]=rnd.nextFloat();sy[i]=rnd.nextFloat()*0.75f;sr[i]=1+rnd.nextFloat()*2.2f;}}
  @Override protected void onDraw(Canvas cv){
   int w=getWidth(),h=getHeight();
   p.setShader(new LinearGradient(0,0,0,h,new int[]{0xFFE7E2F4,0xFFF3EAF0,0xFFF7E9DC},null,Shader.TileMode.CLAMP));
   p.setStyle(Paint.Style.FILL);cv.drawRect(0,0,w,h,p);p.setShader(null);
   // stars
   p.setColor(0x99FFFFFF);
   for(int i=0;i<70;i++)cv.drawCircle(sx[i]*w,sy[i]*h,sr[i],p);
   // orbit ring around clock
   float cx=w/2f,cy=dp(52)+dp(64),r=w*0.34f;
   p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(2);p.setColor(0x665B6B8C);
   cv.drawCircle(cx,cy,r,p);
   p.setStrokeWidth(1.5f);p.setColor(0x448FA3BF);
   cv.drawCircle(cx,cy,r+dp(14),p);
   // orbit dots
   p.setStyle(Paint.Style.FILL);
   dot(cv,cx,cy-r,dp(5),0xFFE07856);dot(cv,cx+r,cy,dp(4),0xFF4E9B8F);
   dot(cv,cx-r,cy,dp(4),0xFF7C6BB5);dot(cv,cx+r*0.7f,cy+r*0.7f,dp(3.5f),0xFFE8B34B);
   // side dotted arcs
   p.setColor(0x776B8C7A);
   for(float t=0;t<=1;t+=0.045f){
    float y=h*0.28f+t*h*0.55f;
    cv.drawCircle(w*0.045f+ (float)Math.sin(t*Math.PI)*w*0.05f,y,2.2f,p);
    cv.drawCircle(w*0.955f-(float)Math.sin(t*Math.PI)*w*0.05f,y,2.2f,p);
   }
   // mountains
   Path m1=new Path();m1.moveTo(0,h);m1.lineTo(0,h*0.90f);
   m1.quadTo(w*0.18f,h*0.82f,w*0.38f,h*0.90f);m1.quadTo(w*0.58f,h*0.97f,w*0.78f,h*0.89f);
   m1.quadTo(w*0.92f,h*0.84f,w,h*0.90f);m1.lineTo(w,h);m1.close();
   p.setColor(0x55A9BCD4);cv.drawPath(m1,p);
   Path m2=new Path();m2.moveTo(0,h);m2.lineTo(0,h*0.96f);
   m2.quadTo(w*0.3f,h*0.90f,w*0.55f,h*0.96f);m2.quadTo(w*0.8f,h*1.0f,w,h*0.95f);
   m2.lineTo(w,h);m2.close();
   p.setColor(0x66C9D8E8);cv.drawPath(m2,p);
  }
  void dot(Canvas cv,float x,float y,float r,int color){p.setColor(color);cv.drawCircle(x,y,r,p);}
 }
}
