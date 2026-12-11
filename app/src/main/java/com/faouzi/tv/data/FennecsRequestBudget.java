package com.faouzi.tv.data;

import org.json.*;

final class FennecsRequestBudget {
 static final int DAILY=75, LOOKUP=10, MINUTE=3;
 private FennecsRequestBudget(){}
 static boolean allowed(int daily,int lookup,int minute, boolean interactive){
  return daily>=0&&lookup>=0&&minute>=0&&daily<DAILY&&minute<MINUTE&&(!interactive||lookup<LOOKUP);
 }
 static long cooldown(int status,String after){
  if(status==403||status==401)return 4*60*60_000L;
  if(status!=429)return 0;
  long seconds=1800;
  if(after!=null)try{seconds=Math.max(1800,Math.min(7200,Long.parseLong(after.trim())));}catch(NumberFormatException ignored){}
  return seconds*1000L;
 }
 static boolean quotaReply(String json){
  try{
   JSONObject faults=new JSONObject(json).optJSONObject("errors");
   return faults!=null&&(faults.has("requests")||faults.has("rateLimit")||faults.has("rate"));
  }catch(JSONException bad){return false;}
 }
}
