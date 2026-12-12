package com.faouzi.tv.data;

import android.app.*;
import android.app.job.*;
import android.content.*;
import android.os.*;
import android.text.InputType;
import android.widget.*;
import com.faouzi.tv.R;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.*;
import javax.net.ssl.HttpsURLConnection;

/** Up to three explicitly configured clubs or a fixture, with up to six players, bounded persisted scheduling, no key in the build. */
public final class FennecsFixtureJob extends JobService {
 private static final int ID=48120, MAX_BYTES=1024*1024;
 private static final String CHANNEL="fennecs-match-v1";
 private volatile Object active;
 private static SharedPreferences prefs(Context c){return c.getSharedPreferences("fennecs-fixture",MODE_PRIVATE);}
 private static JobScheduler jobs(Context c){return (JobScheduler)c.getSystemService(JOB_SCHEDULER_SERVICE);}
 private static NotificationManager notifications(Context c){return (NotificationManager)c.getSystemService(NOTIFICATION_SERVICE);}
 private static void hint(Context c,String m){Toast.makeText(c,m,Toast.LENGTH_LONG).show();}
 private static EditText field(Activity a,LinearLayout box,String hint,int kind){
  EditText e=new EditText(a);e.setSingleLine();e.setHint(hint);e.setSaveEnabled(false);e.setInputType(kind);
  if(Build.VERSION.SDK_INT>=26)e.setImportantForAutofill(android.view.View.IMPORTANT_FOR_AUTOFILL_NO);
  box.addView(e);return e;
 }
 public static void open(Context c){
  while(c instanceof ContextWrapper&&!(c instanceof Activity)){
   Context base=((ContextWrapper)c).getBaseContext();if(base==c)break;c=base;
  }
  if(!(c instanceof Activity)||((Activity)c).isFinishing())return;
  Activity a=(Activity)c;
  if(Build.VERSION.SDK_INT<23){hint(a,"Version Android trop ancienne pour stocker la clé.");return;}
  if(Build.VERSION.SDK_INT>=33&&a.checkSelfPermission("android.permission.POST_NOTIFICATIONS")!=android.content.pm.PackageManager.PERMISSION_GRANTED){
   a.requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"},ID);return;
  }
  SharedPreferences st=prefs(a);
  LinearLayout box=new LinearLayout(a);box.setOrientation(LinearLayout.VERTICAL);
  TextView info=new TextView(a);
  String indicator=FennecsAutoStore.enabled(st)?FennecsAutoStore.players(st).length+
    " joueurs listés par la source · "+FennecsAutoStore.teams(st).length+
    " équipes retrouvées.": "Suivi automatique désactivé.";
  info.setText(indicator+"\nEffectif senior Algérie et clubs associés découverts progressivement. Couverture partielle ; aucun club ou match à saisir.");box.addView(info);
  EditText key=field(a,box,"Clé API-Football (vide si déjà enregistrée)",InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_PASSWORD|InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
  new AlertDialog.Builder(a).setTitle("Suivre les Fennecs automatiquement").setView(box)
    .setNegativeButton("Retour",null).setNeutralButton("Désactiver et oublier",(d,i)->{
     SharedPreferences.Editor change=resetSelection(st).remove("key").remove("autoAlgeria");
     if(change.commit()){
      JobScheduler js=jobs(a);if(js!=null)js.cancel(ID);hide(a);hint(a,"Suivi désactivé, clé oubliée.");
     }else hint(a,"Désactivation non enregistrée.");
    }).setPositiveButton("Activer",(d,i)->{
     String input=key.getText().toString().trim();key.setText("");
     try{
      String encrypted=input.isEmpty()?st.getString("key",""):FennecsUserKey.protect(input);
      if(encrypted.isEmpty()){hint(a,"Enregistre ta clé API-Football pour commencer.");return;}
      if(!input.isEmpty()||!FennecsAutoStore.enabled(st)){
       SharedPreferences.Editor change=resetSelection(st).putString("key",encrypted).putBoolean("autoAlgeria",true);
       if(!input.isEmpty())change.remove("sourceWait");
       if(!change.commit())throw new IOException();
       hide(a);
      }
      hint(a,schedule(a)?"Suivi programmé. La découverte peut prendre plusieurs jours.":"Configuration enregistrée ; planification non confirmée.");
     }catch(Exception invalid){hint(a,"La clé n’a pas pu être enregistrée.");}
    }).show();
 }
 private static SharedPreferences.Editor resetSelection(SharedPreferences st){
  SharedPreferences.Editor change=st.edit().putLong("version",st.getLong("version",0)+1L);
  for(String name:new String[]{"match","kick","players","player","club","clubs","seen","completed","live","lastClosed"})change.remove(name);
  FennecsClubCache.clear(st,change);FennecsAutoStore.reset(change);
  return change;
 }
 private static boolean reserve(SharedPreferences st,long now,boolean interactive){
  long day=now/86_400_000L, minute=now/60_000L;
  if(st.getLong("day",-1)>day||st.getLong("budgetMinute",-1)>minute)return false;
  if(st.getLong("sourceWait",0)>now)return false;
  boolean sameDay=st.getLong("day",-1)==day;
  int count=sameDay?st.getInt("count",0):0;
  int lookups=sameDay?st.getInt("lookups",0):0;
  int minuteCount=st.getLong("budgetMinute",-1)==minute?st.getInt("minuteCount",0):0;
  if(!FennecsRequestBudget.allowed(count,lookups,minuteCount,interactive))return false;
  return st.edit().putLong("day",day).putInt("count",count+1).putInt("lookups",lookups+(interactive?1:0))
     .putLong("budgetMinute",minute).putInt("minuteCount",minuteCount+1).commit();
 }
 private static boolean schedule(Context c){
  SharedPreferences st=prefs(c);JobScheduler js=jobs(c);if(js==null)return false;
  long now=System.currentTimeMillis(), k=st.getLong("kick",0);
  int fixture=st.getInt("match",0);
  int[] clubs=FennecsClubCache.clubs(st);
  long next=FennecsFixturePlan.next(now,k,st.getLong("last",0),fixture>0&&st.contains("key"));
  if(fixture>0&&(next==0||!FennecsFixturePlan.active(next,k))){
   if(!close(st,fixture)){js.cancel(ID);return false;}
   next=0;
  }
  if(next==0&&clubs.length>0&&st.contains("key")){
   long due=FennecsClubCache.next(st,now,clubs).at;
   if(due>0)next=Math.max(due,st.getLong("last",0)+FennecsFixturePlan.CADENCE);
  }
  if(fixture==0||next==0){
   long auto=FennecsAutoStore.next(st,now);
   if(auto>0&&(next==0||auto<next))next=Math.max(auto,st.getLong("last",0)+FennecsFixturePlan.CADENCE);
  }
  if(next==0){js.cancel(ID);return false;}
  final long quota=quotaWait(st,now);
  if(quota>0){
   if(clubs.length==0&&!FennecsFixturePlan.active(quota,k)){js.cancel(ID);return false;}
   next=Math.max(next,quota);
  }
  try{
   PersistableBundle data=new PersistableBundle();data.putLong("version",st.getLong("version",0));
   return js.schedule(new JobInfo.Builder(ID,new ComponentName(c,FennecsFixtureJob.class))
     .setExtras(data).setMinimumLatency(Math.max(1000L,next-now)).setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
     .setPersisted(true).build())==JobScheduler.RESULT_SUCCESS;
  }catch(RuntimeException refused){return false;}
 }
 /** Called even during a transient switch to Direct. Changes survive process restart. */
 static boolean configured(Context c){return FennecsAutoStore.enabled(prefs(c))||prefs(c).getInt("match",0)>0||FennecsClubCache.clubs(prefs(c)).length>0;}
 static void modeChanged(Context c,boolean muted){
  SharedPreferences st=prefs(c);if(!configured(c))return;
  st.edit().putLong("mute",st.getLong("mute",0)+1L).commit();
  if(muted)hide(c);
 }
 private static void hide(Context c){
  try{NotificationManager nm=notifications(c);if(nm!=null)nm.cancel(CHANNEL,ID);}catch(RuntimeException ignored){}
 }
 @Override public boolean onStartJob(JobParameters p){
  if(p.getJobId()!=ID||active!=null)return false;
  SharedPreferences st=prefs(this);
  long now=System.currentTimeMillis(), version=p.getExtras().getLong("version",0);
  int fixture=st.getInt("match",0);
  int[] clubs=FennecsClubCache.clubs(st);
  FennecsClubRotation.Next auto=fixture==0?FennecsClubCache.next(st,now,clubs):null;
  long bootstrapAt=fixture==0?FennecsAutoStore.next(st,now):0;
  boolean buildRoster=bootstrapAt>0&&(auto==null||auto.at==0||bootstrapAt<auto.at);
  FennecsAutomaticRoster.Step step=buildRoster&&bootstrapAt<=now?FennecsAutoStore.step(st,now):null;
  boolean discovery=!buildRoster&&auto!=null&&auto.discover>0;
  int club=discovery?auto.discover:0;
  long kick=st.getLong("kick",0), mute=st.getLong("mute",0), last=st.getLong("last",0);
  if(version!=st.getLong("version",-1)||!st.contains("key"))return false;
  if(fixture<=0&&!buildRoster&&auto!=null&&auto.select!=null){
   if(auto.at<=now&&st.edit().putInt("match",auto.select.fixture).putLong("kick",auto.select.kick)
    .remove("seen").remove("completed").remove("live").commit())new Handler(Looper.getMainLooper()).post(()->schedule(this));
   else if(auto.at>now)new Handler(Looper.getMainLooper()).post(()->schedule(this));
   return false;
  }
  if(buildRoster&&step==null){
   new Handler(Looper.getMainLooper()).post(()->schedule(this));return false;
  }
  if(fixture<=0&&!discovery&&!buildRoster)return false;
  final int[] players;
  try {
   String ids=st.getString("players",Integer.toString(st.getInt("player",0)));
   players=FennecsAutoStore.enabled(st)?FennecsAutoStore.players(st):FennecsClubDiscovery.players(ids);
   if(fixture>0&&players.length==0)return false;
  }catch(IllegalArgumentException invalid){return false;}
  long next=buildRoster?bootstrapAt:discovery?auto.at:FennecsFixturePlan.next(now,kick,last,true);
  if(next==0&&discovery)return false;
  if(next==0||Math.max(next,last+FennecsFixturePlan.CADENCE)>now){new Handler(Looper.getMainLooper()).post(()->schedule(this));return false;}
  if(!reserve(st,now,false)){new Handler(Looper.getMainLooper()).post(()->schedule(this));return false;}
  SharedPreferences.Editor start=st.edit().putLong("last",now);
  if(buildRoster)FennecsAutoStore.started(st,start,now);
  if(discovery)start.putLong("lastDiscovery",now).putLong(FennecsClubCache.key(club,"tried"),now);
  if(!start.commit())return false;
  Object token=new Object();active=token;
  boolean mutedAtStart=Fennecs.INSTANCE.spoilerMuted();
  String secured=st.getString("key","");
  new Thread(()->{
   FennecsFixturePlan.Match parsed=null;
   FennecsClubDiscovery.Candidate selected=null;long hold=0;
   Object rosterAnswer=null;
   try{
    if(active==token){
     String key=FennecsUserKey.read(secured);
     if(buildRoster)rosterAnswer=FennecsAutoStore.read(request(step.route,key),step,FennecsAutoStore.selection(st));
     else if(discovery)selected=FennecsClubDiscovery.upcoming(fetch(0,club,key),club,st.getInt("lastClosed",0),System.currentTimeMillis());
     else parsed=FennecsApiFixture.decodeAll(fetch(fixture,0,key),fixture,players);
    }
   }catch(RemoteLimit limited){hold=limited.delay;}
   catch(Exception failure){/* No network error exposes URL or token. */}
   final long cooldown=hold;
   final FennecsFixturePlan.Match match=parsed;
   final Object rosterResult=rosterAnswer;
   final FennecsClubDiscovery.Candidate candidate=selected;
   new Handler(Looper.getMainLooper()).post(()->{
    if(active!=token)return;
    active=null; jobFinished(p,false);
    if(version!=st.getLong("version",-1))return;
    if(cooldown>0)hold(st,cooldown);
    if(buildRoster){
     FennecsAutoStore.apply(st,step,rosterResult,System.currentTimeMillis());
    }else if(discovery){
     if(candidate!=null)st.edit().putInt(FennecsClubCache.key(club,"fixture"),candidate.id)
        .putLong(FennecsClubCache.key(club,"kick"),candidate.kick)
        .putLong(FennecsClubCache.key(club,"observed"),System.currentTimeMillis()).commit();
    }else if(match!=null&&!FennecsFixturePlan.verifyTime(kick,match.kickoff)){
     if(clubs.length>0){
      SharedPreferences.Editor edit=st.edit().remove("match").remove("kick").putLong("lastDiscovery",now);
      for(int c:clubs)if(st.getInt(FennecsClubCache.key(c,"fixture"),0)==fixture)edit.remove(FennecsClubCache.key(c,"fixture"));
      edit.commit();
     }
     else close(st,fixture); // A changed schedule is not announced before it is discovered again.
    }else{
     boolean muteNow=mutedAtStart||Fennecs.INSTANCE.spoilerMuted()||mute!=st.getLong("mute",0);
     if(match!=null){
      match.automaticallyScheduled=FennecsAutoStore.enabled(st);
      publishFresh(st,match,muteNow,now);
     }
     if(match!=null&&(match.finished()||Arrays.asList("PST","CANC","SUSP","ABD","AWD","WO").contains(match.status)))close(st,fixture);
    }
    schedule(this);
   });
  },"fennecs-selected-fixture").start();
  return true;
 }
 @Override public boolean onStopJob(JobParameters p){
  active=null;
  SharedPreferences st=prefs(this);
  return p.getJobId()==ID&&p.getExtras().getLong("version",0)==st.getLong("version",-1)&&
       (FennecsAutoStore.enabled(st)||FennecsClubCache.clubs(st).length>0||(st.getInt("match",0)>0&&FennecsFixturePlan.active(System.currentTimeMillis(),st.getLong("kick",0))));
 }
 private void publishFresh(SharedPreferences st,FennecsFixturePlan.Match f,boolean mute,long started){
  long now=System.currentTimeMillis(), old=st.getLong("completed",0), muteEpoch=st.getLong("mute",0);
  if(now<started||now-started>25_000L)return;
  boolean baseline=old<=0||now-old>6*60_000L||st.getLong("completedMute",-1)!=muteEpoch;
  Set<String> seen=new HashSet<>(st.getStringSet("seen",Collections.emptySet()));
  List<String> messages=FennecsFixturePlan.accept(now,f,mute,baseline,st.getBoolean("live",false),seen);
  if(seen.size()>700||!st.edit().putStringSet("seen",seen).putLong("completed",now).putLong("completedMute",muteEpoch)
       .putBoolean("live",f.live()||st.getBoolean("live",false)).commit()||messages.isEmpty()||Fennecs.INSTANCE.spoilerMuted())return;
  try{
   NotificationManager n=notifications(this);
   if(n==null||Build.VERSION.SDK_INT>=24&&!n.areNotificationsEnabled())return;
   Notification.Builder b;
   if(Build.VERSION.SDK_INT>=26){
    n.createNotificationChannel(new NotificationChannel(CHANNEL,"Fennecs : alertes de match",NotificationManager.IMPORTANCE_HIGH));
    if(n.getNotificationChannel(CHANNEL)==null||n.getNotificationChannel(CHANNEL).getImportance()==NotificationManager.IMPORTANCE_NONE)return;
    b=new Notification.Builder(this,CHANNEL).setTimeoutAfter(120_000L);
   }else b=new Notification.Builder(this);
   String message=android.text.TextUtils.join(" · ",messages);
   n.notify(CHANNEL,ID,b.setSmallIcon(R.mipmap.ic_launcher).setContentTitle(f.name).setContentText(message)
     .setStyle(new Notification.BigTextStyle().bigText(message)).setPriority(Notification.PRIORITY_HIGH)
     .setVisibility(Notification.VISIBILITY_PRIVATE).setLocalOnly(true).setAutoCancel(true).build());
  }catch(RuntimeException ignored){}
 }
 private static long quotaWait(SharedPreferences st,long now){
  long sourceWait=st.getLong("sourceWait",0);
  long day=now/86_400_000L, minute=now/60_000L;
  if(sourceWait>now)return sourceWait;
  if(st.getLong("day",-1)>day||st.getLong("budgetMinute",-1)>minute)return now+60_000L;
  if(day==st.getLong("day",-1)&&st.getInt("count",0)>=FennecsRequestBudget.DAILY)return (day+1)*86_400_000L;
  return minute==st.getLong("budgetMinute",-1)&&st.getInt("minuteCount",0)>=FennecsRequestBudget.MINUTE?(minute+1)*60_000L:0;

 }
 private static void hold(SharedPreferences st,long wait){
  st.edit().putLong("sourceWait",Math.max(st.getLong("sourceWait",0),System.currentTimeMillis()+wait)).commit();
 }
 private static final class RemoteLimit extends IOException {
  final long delay;
  RemoteLimit(long delay){this.delay=delay;}
 }
 private static boolean close(SharedPreferences st,int fixture){
  return st.edit().remove("match").remove("kick").putInt("lastClosed",fixture).commit();
 }
 private static String fetch(int fixture,int club,String key)throws Exception{
  if((fixture<=0&&club<=0)||!key.matches("[A-Za-z0-9_-]{24,80}"))throw new IOException();
  return request("/fixtures"+(fixture>0?"?id="+fixture:"?team="+club+"&next=3"),key);
 }
 private static String request(String path,String key)throws Exception{
  if(!key.matches("[A-Za-z0-9_-]{24,80}"))throw new IOException();
  HttpsURLConnection c=(HttpsURLConnection)new URL("https://v3.football.api-sports.io"+path).openConnection();
  c.setConnectTimeout(5000);c.setReadTimeout(6000);c.setInstanceFollowRedirects(false);c.setUseCaches(false);
  c.setRequestProperty("Accept","application/json");c.setRequestProperty("x-apisports-key",key);
  try{
   int status=c.getResponseCode();
   long pause=FennecsRequestBudget.cooldown(status,c.getHeaderField("Retry-After"));
   if(pause>0)throw new RemoteLimit(pause);
   if(status!=200||c.getContentLength()>MAX_BYTES)throw new IOException();
   try(InputStream in=c.getInputStream();ByteArrayOutputStream out=new ByteArrayOutputStream()){
    byte[] b=new byte[4096];int r;
    while((r=in.read(b))!=-1){if(out.size()+r>MAX_BYTES)throw new IOException();out.write(b,0,r);}
    String decoded=new String(out.toByteArray(),StandardCharsets.UTF_8);
    if(FennecsRequestBudget.quotaReply(decoded))throw new RemoteLimit(FennecsRequestBudget.cooldown(429,null));
    return decoded;
   }
  }finally{c.disconnect();}
 }
}
