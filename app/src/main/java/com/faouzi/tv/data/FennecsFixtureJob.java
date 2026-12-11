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
  LinearLayout box=new LinearLayout(a);box.setOrientation(LinearLayout.VERTICAL);
  TextView info=new TextView(a);
  SharedPreferences current=prefs(a);
  String indicator=current.getInt("match",0)>0?"Match suivi #"+current.getInt("match",0)+" · participation à confirmer."
    :FennecsClubCache.clubs(current).length>0?"Recherche programmée · "+FennecsClubCache.clubs(current).length+" club(s)."
    :"Aucun suivi API-Football activé.";
  info.setText(indicator+"\nChoisis un club pour trouver ses prochains matchs, ou saisis l’identifiant et l’heure du match à suivre.");box.addView(info);
  EditText key=field(a,box,"Clé API-Football (vide = garder la précédente)",InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_PASSWORD|InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
  EditText club=field(a,box,"IDs clubs (3 max, séparés par des espaces)",InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
  EditText fixture=field(a,box,"Identifiant du match (suivi manuel)",InputType.TYPE_CLASS_NUMBER);
  EditText player=field(a,box,"Identifiants joueurs séparés par des espaces (6 max)",InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
  EditText kickoff=field(a,box,"Date/heure : AAAA-MM-JJ HH:MM",InputType.TYPE_CLASS_DATETIME|InputType.TYPE_DATETIME_VARIATION_NORMAL);
  if(current.contains("clubs"))club.setText(current.getString("clubs",""));
  else if(current.getInt("club",0)>0)club.setText(Integer.toString(current.getInt("club",0)));
  player.setText(current.getString("players",""));
  Button search=new Button(a);search.setText("Choisir un joueur par nom");box.addView(search);
  search.setOnClickListener(v->lookupClub(a,key,club,player));
  ScrollView form=new ScrollView(a);form.addView(box);
  new AlertDialog.Builder(a).setTitle("Suivre des joueurs · configuration locale").setView(form)
    .setNegativeButton("Retour",null).setNeutralButton("Désactiver / oublier",(d,i)->{
     SharedPreferences st=prefs(a);
     SharedPreferences.Editor change=st.edit().remove("key").remove("match").remove("club").remove("clubs").remove("players").remove("player").remove("kick").putLong("version",st.getLong("version",0)+1L);
     FennecsClubCache.clear(st,change);
     if(change.commit()){
      JobScheduler js=jobs(a);if(js!=null)js.cancel(ID);hide(a);hint(a,"Suivi désactivé et clé oubliée.");
     }else hint(a,"Désactivation non enregistrée.");
    }).setPositiveButton("Activer le suivi",(d,i)->{
      String input=key.getText().toString().trim();key.setText("");
      try {
       SharedPreferences st=prefs(a);
       String encrypted=input.isEmpty()?st.getString("key",""):FennecsUserKey.protect(input);
       int f=fixture.length()==0?0:Integer.parseInt(fixture.getText().toString().trim());
       String scheduledClubs=club.getText().toString().trim();
       int[] selectedClubs=FennecsClubRotation.clubs(scheduledClubs);
       boolean auto=selectedClubs.length>0;
       String names=player.getText().toString().trim();FennecsClubDiscovery.players(names);
       if(f<0||auto&&f>0)throw new IllegalArgumentException("Un seul mode");
       SimpleDateFormat sdf=new SimpleDateFormat("yyyy-MM-dd HH:mm",Locale.ROOT);sdf.setLenient(false);
       String date=kickoff.getText().toString().trim();
       if(!auto&&!date.matches("[0-9]{4}-[0-9]{2}-[0-9]{2} [0-9]{2}:[0-9]{2}"))throw new IllegalArgumentException();
       long k=auto?0:sdf.parse(date).getTime(), now=System.currentTimeMillis();
       if(encrypted.isEmpty()||!auto&&(f<=0||k<=now||k>now+FennecsClubDiscovery.AGE))throw new IllegalArgumentException();
       SharedPreferences.Editor change=st.edit().putString("key",encrypted).putInt("match",f).remove("club").putString("clubs",scheduledClubs)
          .putString("players",names).putLong("kick",k).remove("lastClosed").putLong("version",st.getLong("version",0)+1L)
          .remove("seen").remove("completed").remove("live");
       FennecsClubCache.clear(st,change);
       if(!input.isEmpty())change.remove("sourceWait");
       if(!change.commit())throw new IOException();
       hide(a);
       hint(a,schedule(a)?(auto?"Recherche programmée. Une feuille de match publiée sera nécessaire au rappel.":"Match programmé, données à vérifier."):"Réglage enregistré, planification refusée par la télé.");
      }catch(Exception invalid){hint(a,"Vérifie la clé, les identifiants et une heure future (sept jours maximum).");}
    }).show();
 }
 private static boolean lookupActive;
 private static final LinkedHashMap<Integer,List<FennecsRoster.Option>> rosterCache=new LinkedHashMap<>();
 private static final HashMap<Integer,Long> rosterTime=new HashMap<>();
 private interface Lookup<T>{T read(String token)throws Exception;}
 private interface Result<T>{void accept(T result);}
 private static <T> void lookup(Activity a,EditText password,Lookup<T> work,Result<T> done){
  SharedPreferences st=prefs(a);
  String offered=password.getText().toString().trim();
  String saved=st.getString("key","");
  if(offered.isEmpty()&&saved.isEmpty()){
   hint(a,"Renseigne ta clé API-Football avant la consultation.");return;
  }
  if(!offered.isEmpty()&&!offered.matches("[A-Za-z0-9_-]{24,80}")){hint(a,"Format de clé non reconnu.");return;}
  if(lookupActive){hint(a,"Une consultation est déjà en cours.");return;}
  if(!reserve(st,System.currentTimeMillis(),true)){hint(a,"Limite de consultation atteinte. Réessaie plus tard.");return;}
  lookupActive=true;
  new Thread(()->{
   T outcome=null;long hold=0;
   try{outcome=work.read(offered.isEmpty()?FennecsUserKey.read(saved):offered);}
   catch(RemoteLimit rejected){hold=rejected.delay;}
   catch(Exception failure){/* no query or credential in error output */}
   final long cooldown=hold;
   final T result=outcome;
   a.runOnUiThread(()->{
    lookupActive=false;
    if(cooldown>0)hold(st,cooldown);
    if(a.isFinishing()||a.isDestroyed()||!password.isAttachedToWindow())return;
    if(result==null)hint(a,"Source indisponible : vérifie la clé, la couverture ou le quota.");
    else done.accept(result);
   });
  },"fennecs-roster").start();
 }
 private static void lookupClub(Activity a,EditText password,EditText clubs,EditText players){
  LinearLayout box=new LinearLayout(a);box.setOrientation(LinearLayout.VERTICAL);
  EditText q=field(a,box,"Nom du club (3 lettres minimum)",InputType.TYPE_CLASS_TEXT);
  new AlertDialog.Builder(a).setTitle("Trouver un club").setView(box).setNegativeButton("Retour",null)
   .setPositiveButton("Chercher avec API-Football",(d,i)->{
    final String route;
    try{route=FennecsRoster.teamSearch(q.getText().toString());}
    catch(Exception bad){hint(a,"Entre au moins trois lettres du nom du club.");return;}
    lookup(a,password,key->FennecsRoster.teams(request(route,key)),list->{
     if(list.isEmpty()){hint(a,"Aucun club trouvé pour ce nom.");return;}
     String[] rows=new String[list.size()];
     for(int n=0;n<rows.length;n++)rows[n]=list.get(n).name+" · "+list.get(n).detail;
     new AlertDialog.Builder(a).setTitle("Choisis le club exact").setItems(rows,(v,j)->lookupSquad(a,password,clubs,players,list.get(j)))
      .setNegativeButton("Retour",null).show();
    });
   }).show();
 }
 private static void lookupSquad(Activity a,EditText password,EditText clubs,EditText players,FennecsRoster.Option club){
  Long time=rosterTime.get(club.id);List<FennecsRoster.Option> cached=rosterCache.get(club.id);
  long now=System.currentTimeMillis();
  if(time!=null&&cached!=null&&now>=time&&now-time<=30*60_000L){pickPlayer(a,clubs,players,club,cached);return;}
  lookup(a,password,key->FennecsRoster.squad(request(FennecsRoster.squad(club.id),key),club.id),list->{
   if(rosterCache.size()>=3&&!rosterCache.containsKey(club.id)){
    int oldest=rosterCache.keySet().iterator().next();rosterCache.remove(oldest);rosterTime.remove(oldest);
   }
   rosterTime.put(club.id,System.currentTimeMillis());rosterCache.put(club.id,list);
   pickPlayer(a,clubs,players,club,list);
  });
 }
 private static void pickPlayer(Activity a,EditText clubs,EditText players,FennecsRoster.Option club,List<FennecsRoster.Option> list){
  if(list.isEmpty()){hint(a,"Effectif non disponible.");return;}
  LinearLayout box=new LinearLayout(a);box.setOrientation(LinearLayout.VERTICAL);
  EditText q=field(a,box,"Nom ou prénom du joueur (facultatif)",InputType.TYPE_CLASS_TEXT);
  new AlertDialog.Builder(a).setTitle("Effectif API-Football · "+club.name).setView(box).setNegativeButton("Retour",null)
   .setPositiveButton("Voir les joueurs",(d,i)->{
    List<FennecsRoster.Option> matches=FennecsRoster.search(list,q.getText().toString());
    if(matches.isEmpty()){hint(a,"Ce nom ne figure pas dans l’effectif reçu.");return;}
    String[] rows=new String[matches.size()];
    for(int n=0;n<rows.length;n++)rows[n]=matches.get(n).name+" · #"+matches.get(n).id;
    new AlertDialog.Builder(a).setTitle("Choisis le joueur à suivre").setItems(rows,(v,j)->{
     try{
      String c=addSelection(clubs.getText().toString(),club.id), p=addSelection(players.getText().toString(),matches.get(j).id);
      FennecsClubRotation.clubs(c);FennecsClubDiscovery.players(p);
      clubs.setText(c);players.setText(p);
      hint(a,matches.get(j).name+" ajouté. Valide ensuite « Activer le suivi ».");
     }catch(IllegalArgumentException ex){hint(a,"Vérifie les champs : 3 clubs et 6 joueurs au maximum.");}
    }).setNegativeButton("Retour",null).show();
   }).show();
 }
 private static String addSelection(String original,int id){
  String result=original.trim();
  if(result.isEmpty())return Integer.toString(id);
  for(int x:FennecsClubDiscovery.players(result))if(x==id)return result;
  return result+" "+id;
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
 static boolean configured(Context c){return prefs(c).getInt("match",0)>0||FennecsClubCache.clubs(prefs(c)).length>0;}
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
  boolean discovery=auto!=null&&auto.discover>0;
  int club=discovery?auto.discover:0;
  long kick=st.getLong("kick",0), mute=st.getLong("mute",0), last=st.getLong("last",0);
  if(version!=st.getLong("version",-1)||!st.contains("key"))return false;
  if(fixture<=0&&auto!=null&&auto.select!=null){
   if(auto.at<=now&&st.edit().putInt("match",auto.select.fixture).putLong("kick",auto.select.kick)
    .remove("seen").remove("completed").remove("live").commit())new Handler(Looper.getMainLooper()).post(()->schedule(this));
   else if(auto.at>now)new Handler(Looper.getMainLooper()).post(()->schedule(this));
   return false;
  }
  if(fixture<=0&&!discovery)return false;
  final int[] players;
  try {
   String ids=st.getString("players",Integer.toString(st.getInt("player",0)));
   players=FennecsClubDiscovery.players(ids);
  }catch(IllegalArgumentException invalid){return false;}
  long next=discovery?auto.at:FennecsFixturePlan.next(now,kick,last,true);
  if(next==0&&discovery)return false;
  if(next==0||Math.max(next,last+FennecsFixturePlan.CADENCE)>now){new Handler(Looper.getMainLooper()).post(()->schedule(this));return false;}
  if(!reserve(st,now,false)){new Handler(Looper.getMainLooper()).post(()->schedule(this));return false;}
  SharedPreferences.Editor start=st.edit().putLong("last",now);
  if(discovery)start.putLong("lastDiscovery",now).putLong(FennecsClubCache.key(club,"tried"),now);
  if(!start.commit())return false;
  Object token=new Object();active=token;
  boolean mutedAtStart=Fennecs.INSTANCE.spoilerMuted();
  String secured=st.getString("key","");
  new Thread(()->{
   FennecsFixturePlan.Match parsed=null;
   FennecsClubDiscovery.Candidate selected=null;long hold=0;
   try{
    if(active==token){
     String key=FennecsUserKey.read(secured);
     if(discovery)selected=FennecsClubDiscovery.upcoming(fetch(0,club,key),club,st.getInt("lastClosed",0),System.currentTimeMillis());
     else parsed=FennecsApiFixture.decodeAll(fetch(fixture,0,key),fixture,players);
    }
   }catch(RemoteLimit limited){hold=limited.delay;}
   catch(Exception failure){/* No network error exposes URL or token. */}
   final long cooldown=hold;
   final FennecsFixturePlan.Match match=parsed;
   final FennecsClubDiscovery.Candidate candidate=selected;
   new Handler(Looper.getMainLooper()).post(()->{
    if(active!=token)return;
    active=null; jobFinished(p,false);
    if(version!=st.getLong("version",-1))return;
    if(cooldown>0)hold(st,cooldown);
    if(discovery){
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
     if(match!=null)publishFresh(st,match,muteNow,now);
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
       (FennecsClubCache.clubs(st).length>0||(st.getInt("match",0)>0&&FennecsFixturePlan.active(System.currentTimeMillis(),st.getLong("kick",0))));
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
