package com.faouzi.tv.data;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import org.json.*;

/** Automatic mode scope: API-Football's Algeria senior squad, not worldwide Algerian nationality. */
final class FennecsAutomaticRoster {
 static final int PLAYERS=30, TEAMS=8, BOOT_PER_DAY=12;
 static final long M=60_000L, GAP=10*M, REFRESH=7*24*60*M;
 private FennecsAutomaticRoster(){}
 static final class Step {
  final String route; final String kind; final int id;
  Step(String kind,int id,String route){this.kind=kind;this.id=id;this.route=route;}
 }
 static Step step(int selection,int[] roster,int cursor,int pending){
  if(selection<=0)return new Step("selection",0,"/teams?name=Algeria");
  if(roster.length==0)return new Step("roster",selection,"/players/squads?team="+selection);
  if(pending>0)return new Step("verify",pending,"/teams?id="+pending);
  if(cursor<0||cursor>=roster.length)return null;
  final int p=roster[cursor];
  return new Step("association",p,"/players/squads?player="+p);
 }
 static int selection(String raw)throws JSONException{
  JSONArray arr=reply(raw);
  int found=0;
  for(int n=0;n<Math.min(arr.length(),25);n++){
   JSONObject team=obj(arr.optJSONObject(n),"team");
   if(team==null||!team.optBoolean("national",false)||!"Algeria".equalsIgnoreCase(team.optString("name","")))continue;
   int id=team.optInt("id",0);
   if(id<=0||found>0&&found!=id)return 0;
   found=id;
  }
  return found;
 }
 static int[] roster(String raw,int selection)throws JSONException{
  JSONArray arr=reply(raw);
  Set<Integer> ids=new LinkedHashSet<>();
  for(int n=0;n<Math.min(arr.length(),3);n++){
   JSONObject row=arr.optJSONObject(n), team=obj(row,"team");
   if(team==null||team.optInt("id",0)!=selection)continue;
   JSONArray people=row.optJSONArray("players");
   if(people==null)continue;
   for(int j=0;j<Math.min(people.length(),100)&&ids.size()<PLAYERS;j++){
    JSONObject person=people.optJSONObject(j);
    int id=person==null?0:person.optInt("id",0);
    if(id>0&&!person.optString("name","").trim().isEmpty())ids.add(id);
   }
  }
  int[] out=new int[ids.size()];int i=0;for(int id:ids)out[i++]=id;return out;
 }
 /** Squads player route gives associated teams, not definitive current contract; never guess on ambiguity. */
 static int unambiguousAssociation(String raw,int selection)throws JSONException{
  JSONArray arr=reply(raw);
  if(arr.length()>20)return 0;
  Set<Integer> options=new LinkedHashSet<>();
  for(int n=0;n<arr.length();n++){
   JSONObject team=obj(arr.optJSONObject(n),"team");
   if(team==null)continue;
   int id=team.optInt("id",0);
   if(id>0&&id!=selection&&!team.optBoolean("national",false))options.add(id);
  }
  return options.size()==1?options.iterator().next():0;
 }
 static boolean verifiedClub(String raw,int expected)throws JSONException{
  JSONArray arr=reply(raw);
  if(arr.length()!=1)return false;
  JSONObject team=obj(arr.optJSONObject(0),"team");
  return team!=null&&team.optInt("id",0)==expected&&Boolean.FALSE.equals(team.opt("national"));
 }
 static boolean fitsBudget(int today,int global){return today>=0&&today<BOOT_PER_DAY&&global>=0&&global<60;}
 static String ids(int[] a){
  StringBuilder out=new StringBuilder();for(int x:a){if(out.length()>0)out.append(' ');out.append(x);}return out.toString();
 }
 static int[] numbers(String s,int cap){
  List<Integer> ids=new ArrayList<>();
  if(s!=null&&!s.trim().isEmpty()){
   for(String n:s.trim().split(" +"))try{int x=Integer.parseInt(n);if(x>0&&!ids.contains(x)&&ids.size()<cap)ids.add(x);}catch(NumberFormatException ignored){}
  }
  int[] result=new int[ids.size()];for(int i=0;i<result.length;i++)result[i]=ids.get(i);return result;
 }
 private static JSONArray reply(String raw)throws JSONException{
  JSONObject o=new JSONObject(raw);Object err=o.opt("errors");JSONArray r=o.optJSONArray("response");
  if(r==null||err instanceof JSONObject&&((JSONObject)err).length()>0||err instanceof JSONArray&&((JSONArray)err).length()>0)
   throw new JSONException("Source ou couverture indisponible");
  return r;
 }
 private static JSONObject obj(JSONObject o,String key){return o==null?null:o.optJSONObject(key);}
}
