package com.faouzi.tv.data;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import org.json.*;

final class FennecsRoster {
 static final class Option{
  final int id; final String name, detail;
  Option(int id,String name,String detail){this.id=id;this.name=name;this.detail=detail;}
 }
 private FennecsRoster(){}
 static String teamSearch(String text)throws Exception{
  String name=text==null?"":text.trim();
  if(name.length()<3||name.length()>45||!name.matches("[\\p{L}\\p{M} .'-]+"))throw new IllegalArgumentException();
  return "/teams?search="+URLEncoder.encode(name,StandardCharsets.UTF_8.name());
 }
 static String squad(int team){
  if(team<=0)throw new IllegalArgumentException();
  return "/players/squads?team="+team;
 }
 static String normalize(String s){return Normalizer.normalize(s.toLowerCase(Locale.ROOT),Normalizer.Form.NFD).replaceAll("\\p{M}+","");}
 static List<Option> search(List<Option> choices,String q){
  String term=q==null?"":normalize(q.trim());
  List<Option> out=new ArrayList<>();
  for(Option o:choices)if(normalize(o.name).contains(term))out.add(o);
  return out;
 }
 static List<Option> teams(String raw)throws JSONException{
  JSONArray arr=ok(raw);
  List<Option> out=new ArrayList<>();Set<Integer> seen=new HashSet<>();
  for(int n=0;n<Math.min(arr.length(),25);n++){
   JSONObject row=arr.optJSONObject(n);JSONObject item=row==null?null:row.optJSONObject("team");
   if(item==null||item.optBoolean("national",true))continue;
   add(out,seen,item,label(item,"country"));
  }
  return out;
 }
 static List<Option> squad(String raw,int club)throws JSONException{
  JSONArray arr=ok(raw);
  List<Option> out=new ArrayList<>();Set<Integer> seen=new HashSet<>();
  for(int n=0;n<Math.min(arr.length(),3);n++){
   JSONObject row=arr.optJSONObject(n);JSONObject item=row==null?null:row.optJSONObject("team");
   if(item==null||item.optInt("id",0)!=club)continue;
   JSONArray players=row.optJSONArray("players");if(players==null)continue;
   for(int j=0;j<Math.min(players.length(),100);j++)add(out,seen,players.optJSONObject(j),"");
  }
  return out;
 }
 private static void add(List<Option> out,Set<Integer> seen,JSONObject o,String detail){
  if(o==null)return; int id=o.optInt("id",0);String name=label(o,"name");
  if(id>0&&!name.isEmpty()&&seen.add(id))out.add(new Option(id,name,detail));
 }
 private static String label(JSONObject o,String key){
  String s=o.optString(key,"").replaceAll("[\\p{Cc}\\p{Cf}]","").trim();
  return s.substring(0,Math.min(s.length(),60));
 }
 private static JSONArray ok(String raw)throws JSONException{
  JSONObject o=new JSONObject(raw); Object err=o.opt("errors");
  JSONArray r=o.optJSONArray("response");
  if(r==null||err instanceof JSONObject&&((JSONObject)err).length()>0||err instanceof JSONArray&&((JSONArray)err).length()>0)
   throw new JSONException("Source ou couverture indisponible");
  return r;
 }
}
