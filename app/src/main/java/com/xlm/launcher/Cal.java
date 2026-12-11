package com.xlm.launcher;
import android.icu.util.ChineseCalendar;
import java.util.*;
public class Cal{
 static final String[] LM={"正月","二月","三月","四月","五月","六月","七月","八月","九月","十月","冬月","腊月"};
 static final String[] LD={"初一","初二","初三","初四","初五","初六","初七","初八","初九","初十","十一","十二","十三","十四","十五","十六","十七","十八","十九","二十","廿一","廿二","廿三","廿四","廿五","廿六","廿七","廿八","廿九","三十"};
 static final String[] WEEK={"星期日","星期一","星期二","星期三","星期四","星期五","星期六"};
 static ChineseCalendar cc(Date d){ChineseCalendar c=new ChineseCalendar();c.setTime(d);return c;}
 static int lunarMonth(Date d){return cc(d).get(ChineseCalendar.MONTH)+1;}
 static int lunarDay(Date d){return cc(d).get(ChineseCalendar.DAY_OF_MONTH);}
 static boolean leap(Date d){return cc(d).get(ChineseCalendar.IS_LEAP_MONTH)==1;}
 static String lunarShort(Date d){
  int m=lunarMonth(d),da=lunarDay(d);
  if(da==1)return (leap(d)?"闰":"")+LM[m-1];
  return LD[Math.min(29,da-1)];
 }
 static String lunarFull(Date d){
  ChineseCalendar c=cc(d);
  int ey=c.get(ChineseCalendar.EXTENDED_YEAR);
  int idx=((ey-1)%60+60)%60;
  String gan="甲乙丙丁戊己庚辛壬癸",zhi="子丑寅卯辰巳午未申酉戌亥",sx="鼠牛虎兔龙蛇马羊猴鸡狗猪";
  return gan.charAt(idx%10)+""+zhi.charAt(idx%12)+"年（"+sx.charAt(idx%12)+"）"+(leap(d)?"闰":"")+LM[lunarMonth(d)-1]+LD[Math.min(29,lunarDay(d)-1)];
 }
 static String festival(Date d){
  Calendar c=Calendar.getInstance();c.setTime(d);
  int m=c.get(Calendar.MONTH)+1,da=c.get(Calendar.DATE),w=c.get(Calendar.DAY_OF_WEEK);
  int lm=lunarMonth(d),ld=lunarDay(d);
  // lunar festivals (not in leap month)
  if(!leap(d)){
   if(lm==1&&ld==1)return "春节";
   if(lm==1&&ld==15)return "元宵节";
   if(lm==2&&ld==2)return "龙抬头";
   if(lm==5&&ld==5)return "端午节";
   if(lm==7&&ld==7)return "七夕";
   if(lm==7&&ld==15)return "中元节";
   if(lm==8&&ld==15)return "中秋节";
   if(lm==9&&ld==9)return "重阳节";
   if(lm==12&&ld==8)return "腊八节";
   if(lm==12&&ld==23)return "小年";
   // 除夕: next day is lunar new year
   Calendar n=(Calendar)c.clone();n.add(Calendar.DATE,1);
   if(lunarMonth(n.getTime())==1&&lunarDay(n.getTime())==1&&!leap(n.getTime()))return "除夕";
  }
  String st=solarTerm(d);
  if("清明".equals(st))return "清明节";
  if(m==1&&da==1)return "元旦";
  if(m==2&&da==14)return "情人节";
  if(m==3&&da==8)return "妇女节";
  if(m==3&&da==12)return "植树节";
  if(m==4&&da==1)return "愚人节";
  if(m==5&&da==1)return "劳动节";
  if(m==5&&da==4)return "青年节";
  if(m==6&&da==1)return "儿童节";
  if(m==7&&da==1)return "建党节";
  if(m==8&&da==1)return "建军节";
  if(m==9&&da==10)return "教师节";
  if(m==10&&da==1)return "国庆节";
  if(m==12&&da==25)return "圣诞节";
  int nth=(da-1)/7+1;
  if(m==5&&w==Calendar.SUNDAY&&nth==2)return "母亲节";
  if(m==6&&w==Calendar.SUNDAY&&nth==3)return "父亲节";
  if(m==11&&w==Calendar.THURSDAY&&nth==4)return "感恩节";
  return st;
 }
 static final Map<Integer,Map<String,String>> termCache=new HashMap<>();
 static String solarTerm(Date d){
  Calendar c=Calendar.getInstance();c.setTime(d);
  int y=c.get(Calendar.YEAR);
  Map<String,String> map=termCache.get(y);
  if(map==null){map=computeTerms(y);termCache.put(y,map);}
  return map.get((c.get(Calendar.MONTH)+1)+"-"+c.get(Calendar.DATE));
 }
 static Map<String,String> computeTerms(int y){
  String[] names={"小寒","大寒","立春","雨水","惊蛰","春分","清明","谷雨","立夏","小满","芒种","夏至","小暑","大暑","立秋","处暑","白露","秋分","寒露","霜降","立冬","小雪","大雪","冬至"};
  int[] angles={285,300,315,330,345,0,15,30,45,60,75,90,105,120,135,150,165,180,195,210,225,240,255,270};
  Map<String,String> map=new HashMap<>();
  Calendar c=Calendar.getInstance(TimeZone.getTimeZone("Asia/Shanghai"));
  c.set(y,0,1,12,0,0);c.set(Calendar.MILLISECOND,0);
  double prev=sunLongitude(c.getTimeInMillis());
  for(int i=1;i<=366;i++){
   c.add(Calendar.DATE,1);
   if(c.get(Calendar.YEAR)!=y)break;
   double cur=sunLongitude(c.getTimeInMillis());
   for(int t=0;t<24;t++){
    double a=angles[t];
    double p=((prev-a)%360+360)%360, q=((cur-a)%360+360)%360;
    if(p>350&&q<10){ // crossed angle between yesterday noon and today noon
     // closer to which noon?
     Calendar hit=(Calendar)c.clone();
     if(p-360>-q)hit.add(Calendar.DATE,-1);
     map.put((hit.get(Calendar.MONTH)+1)+"-"+hit.get(Calendar.DATE),names[t]);
    }
   }
   prev=cur;
  }
  return map;
 }
 static double sunLongitude(long ms){
  double n=(ms/86400000.0)-10957.5; // days since J2000.0 approx (2000-01-01 12:00 TT ~ 10957.5 epoch days)
  double L=(280.460+0.9856474*n)%360;
  double g=Math.toRadians((357.528+0.9856003*n)%360);
  double lambda=L+1.915*Math.sin(g)+0.020*Math.sin(2*g);
  return ((lambda%360)+360)%360;
 }
}
