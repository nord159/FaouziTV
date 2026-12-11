package com.faouzi.tv.data;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.job.JobInfo;
import android.app.job.JobParameters;
import android.app.job.JobScheduler;
import android.app.job.JobService;
import android.content.ComponentName;
import android.content.Context;
import android.content.ContextWrapper;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.PersistableBundle;
import android.widget.Toast;
import com.faouzi.tv.R;

/** An explicit, local one-shot. No sports data, network requirement or periodic wake. */
public final class FennecsDemoJob extends JobService {
 private static final String CHANNEL="fennecs-test-local-v1", KEY="due";
 private static final int ID=48119;
 private static SharedPreferences state(Context c){return c.getSharedPreferences("fennecs-demo",MODE_PRIVATE);}
 private static NotificationManager notifications(Context c){return (NotificationManager)c.getSystemService(NOTIFICATION_SERVICE);}
 private static JobScheduler jobs(Context c){return (JobScheduler)c.getSystemService(JOB_SCHEDULER_SERVICE);}
 private static void hint(Context c,String m){Toast.makeText(c,m,Toast.LENGTH_LONG).show();}
 private static Activity activity(Context c){
  while(c instanceof ContextWrapper){
   if(c instanceof Activity)return (Activity)c;
   Context base=((ContextWrapper)c).getBaseContext(); if(base==c)break; c=base;
  }
  return null;
 }
 public static void open(Context c){
  Activity a=activity(c); if(a==null||a.isFinishing())return;
  new AlertDialog.Builder(a).setTitle("Notification Fennecs · essai fictif")
   .setMessage("Programme un seul message de test après environ 90 secondes. Tu peux quitter FaouziTV. Si tu ouvres un match avant l’envoi, le message sera annulé.")
   .setNeutralButton("Annuler l’essai",(d,i)->{silence(a);hint(a,"Essai annulé.");})
   .setNegativeButton("Retour",null)
   .setPositiveButton("Programmer",(d,i)->arm(a)).show();
 }
 private static void arm(Activity a){
  if(Fennecs.INSTANCE.spoilerMuted()){hint(a,"Essai indisponible pendant le Direct.");return;}
  if(Build.VERSION.SDK_INT>=33&&a.checkSelfPermission("android.permission.POST_NOTIFICATIONS")!=PackageManager.PERMISSION_GRANTED){
   a.requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"},ID);
   hint(a,"Autorise les notifications, puis programme de nouveau l’essai.");
   return;
  }
  NotificationManager nm=notifications(a);
  if(nm==null||Build.VERSION.SDK_INT>=24&&!nm.areNotificationsEnabled()){
   hint(a,"Autorise les notifications FaouziTV dans les réglages Fire TV.");return;
  }
  JobScheduler js=jobs(a);if(js==null){hint(a,"Planification indisponible.");return;}
  silence(a);
  long due=System.currentTimeMillis()+FennecsDemoWindow.DELAY;
  PersistableBundle args=new PersistableBundle();args.putLong(KEY,due);
  boolean success=false;
  try {
   if(state(a).edit().putLong(KEY,due).commit()){
    JobInfo job=new JobInfo.Builder(ID,new ComponentName(a,FennecsDemoJob.class))
     .setExtras(args).setPersisted(true).setMinimumLatency(FennecsDemoWindow.DELAY).build();
    success=js.schedule(job)==JobScheduler.RESULT_SUCCESS;
   }
  } catch(RuntimeException rejected){ /* no claim of scheduling */ }
  if(!success){silence(a);hint(a,"L’essai n’a pas pu être programmé.");}
  else hint(a,"Essai programmé. Quitte FaouziTV pour le vérifier.");
 }
 /** Same process/main looper as onStartJob. Removes both a pending and a previously shown demo. */
 public static void silence(Context c){
  state(c).edit().remove(KEY).commit();
  try{JobScheduler js=jobs(c);if(js!=null)js.cancel(ID);}catch(RuntimeException ignored){}
  try{NotificationManager nm=notifications(c);if(nm!=null)nm.cancel(CHANNEL,ID);}catch(RuntimeException ignored){}
 }
 @Override public boolean onStartJob(JobParameters p){
  if(p.getJobId()!=ID)return false;
  SharedPreferences st=state(this);
  long due=p.getExtras().getLong(KEY,0);
  long armed=st.getLong(KEY,0);
  boolean allowed=FennecsDemoWindow.allows(System.currentTimeMillis(),due,armed,Fennecs.INSTANCE.spoilerMuted());
  if(armed!=0&&armed==due&&st.edit().remove(KEY).commit()&&allowed)showDemo();
  return false;
 }
 @Override public boolean onStopJob(JobParameters p){return false;}
 private void showDemo(){
  try{
   NotificationManager nm=notifications(this);
   if(nm==null||Build.VERSION.SDK_INT>=24&&!nm.areNotificationsEnabled()||Fennecs.INSTANCE.spoilerMuted())return;
   Notification.Builder b;
   if(Build.VERSION.SDK_INT>=26){
    nm.createNotificationChannel(new NotificationChannel(CHANNEL,"Fennecs : essai local",NotificationManager.IMPORTANCE_HIGH));
    if(nm.getNotificationChannel(CHANNEL)==null||nm.getNotificationChannel(CHANNEL).getImportance()==NotificationManager.IMPORTANCE_NONE)return;
    b=new Notification.Builder(this,CHANNEL).setTimeoutAfter(120_000L);
   }else b=new Notification.Builder(this);
   b.setPriority(Notification.PRIORITY_HIGH).setSmallIcon(R.mipmap.ic_launcher).setLocalOnly(true)
    .setVisibility(Notification.VISIBILITY_PRIVATE).setAutoCancel(true)
    .setContentTitle("Fennecs · notification de test").setContentText("Essai fictif. Aucun résultat de match.");
   nm.notify(CHANNEL,ID,b.build());
  }catch(RuntimeException ignored){/* eligibility, channel and permission can change before delivery */}
 }
}
