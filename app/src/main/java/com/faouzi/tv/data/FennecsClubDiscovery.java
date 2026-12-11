package com.faouzi.tv.data;

import java.util.LinkedHashSet;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/** Explicitly selected club only. No country/identity guessed from a player or publisher name. */
final class FennecsClubDiscovery {
 static final long AGE=7*24*60*60_000L, GAP=4*60*60_000L;
 private FennecsClubDiscovery(){}
 static int[] players(String text){
  if(text==null||!text.matches("[0-9 ,]{1,80}"))throw new IllegalArgumentException();
  LinkedHashSet<Integer> set=new LinkedHashSet<>();
  String[] nums=text.trim().split("[ ,]+");
  for(String n:nums){int id=Integer.parseInt(n);if(id<=0)throw new IllegalArgumentException();set.add(id);}
  if(set.isEmpty()||set.size()>6)throw new IllegalArgumentException();
  int[] out=new int[set.size()];int i=0;for(int id:set)out[i++]=id;return out;
 }
 static long next(long now,long last,boolean enable) {
  if(!enable||now<=0||last>now)return 0;
  return last==0?now:Math.max(now,last+GAP);
 }
 static final class Candidate{
  final int id;final long kick;
  Candidate(int id,long kick){this.id=id;this.kick=kick;}
 }
 static Candidate upcoming(String raw,int club,int finished,long now)throws JSONException{
  JSONObject o=new JSONObject(raw);Object err=o.opt("errors");
  if(err instanceof JSONObject&&((JSONObject)err).length()>0||err instanceof JSONArray&&((JSONArray)err).length()>0)return null;
  JSONArray response=o.optJSONArray("response");
  if(response==null||response.length()>5)return null;
  Candidate chosen=null;
  for(int n=0;n<response.length();n++){
   JSONObject fixture=part(response.optJSONObject(n),"fixture"), teams=part(response.optJSONObject(n),"teams");
   JSONObject state=part(fixture,"status");
   if(fixture==null||state==null||!"NS".equals(state.optString("short")))continue;
   int h=id(part(teams,"home")), a=id(part(teams,"away")), f=id(fixture);
   long stamp=fixture.optLong("timestamp",0);
   if(h<=0||a<=0||h==a||(club!=h&&club!=a)||f<=0||f==finished||stamp<=0||stamp>4102444800L)continue;
   long start=stamp*1000L;
   if(start<=now||start-now>AGE)continue;
   if(chosen==null||start<chosen.kick)chosen=new Candidate(f,start);
  }
  return chosen;
 }
 private static JSONObject part(JSONObject o,String k){return o==null?null:o.optJSONObject(k);}
 private static int id(JSONObject o){return o==null?0:o.optInt("id",0);}
}
