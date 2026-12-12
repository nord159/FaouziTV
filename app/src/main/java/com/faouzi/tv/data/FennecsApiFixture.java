package com.faouzi.tv.data;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/** Projection of /fixtures?id=<fixture>; no queries issued by the decoder. */
final class FennecsApiFixture {
 private FennecsApiFixture(){}
 static FennecsFixturePlan.Match decodeAll(String raw,int fixture,int[] players)throws JSONException{
  if(players.length<1||players.length>FennecsAutomaticRoster.PLAYERS)return null;
  JSONObject envelope=new JSONObject(raw);
  FennecsFixturePlan.Match merged=null;
  for(int player:players){
   FennecsFixturePlan.Match current=decode(envelope,fixture,player);
   if(current==null)return null;
   if(merged==null){
    merged=new FennecsFixturePlan.Match();merged.kickoff=current.kickoff;merged.status=current.status;
    merged.minute=current.minute;merged.name=current.name;
   }
   merged.named|=current.named;
   for(FennecsFixturePlan.Event e:current.events)
    merged.events.add(new FennecsFixturePlan.Event(player+":"+e.id,e.description,e.minute,e.extra));
   if(current.rating!=null)merged.notes.put(player,current.playerLabel+" : "+current.rating);
  }
  return merged;
 }
 static FennecsFixturePlan.Match decode(String raw,int fixture,int player)throws JSONException{
  return decode(new JSONObject(raw),fixture,player);
 }
 private static FennecsFixturePlan.Match decode(JSONObject envelope,int fixture,int player)throws JSONException{
  Object err=envelope.opt("errors");
  if(err instanceof JSONObject&&((JSONObject)err).length()>0||err instanceof JSONArray&&((JSONArray)err).length()>0)return null;
  JSONArray response=envelope.optJSONArray("response");
  if(response==null||response.length()!=1)return null;
  JSONObject row=response.optJSONObject(0);
  JSONObject m=obj(row,"fixture");
  if(m==null||m.optInt("id")!=fixture)return null;
  JSONObject teams=obj(row,"teams"), status=obj(m,"status");
  int home=num(obj(teams,"home")), away=num(obj(teams,"away"));
  String h=label(obj(teams,"home")), a=label(obj(teams,"away"));
  long sec=m.optLong("timestamp",0);
  if(home<=0||away<=0||home==away||h.isEmpty()||a.isEmpty()||status==null||sec<=0||sec>4102444800L)return null;
  FennecsFixturePlan.Match result=new FennecsFixturePlan.Match();
  result.playerLabel="Joueur "+player;result.kickoff=sec*1000L;result.status=status.optString("short","");result.minute=status.optInt("elapsed",-1);result.name=h+" – "+a;
  JSONArray lineups=row.optJSONArray("lineups");
  if(lineups!=null)for(int n=0;n<Math.min(lineups.length(),2);n++){
   JSONObject l=lineups.optJSONObject(n); int club=num(obj(l,"team"));
   if(l!=null&&(club==home||club==away)&&(in(l.optJSONArray("startXI"),player)||in(l.optJSONArray("substitutes"),player)))result.named=true;
  }
  JSONArray events=row.optJSONArray("events");
  if(events!=null)for(int n=0;n<Math.min(events.length(),180);n++){
   JSONObject e=events.optJSONObject(n);
   if(e==null||!"Goal".equals(e.optString("type")))continue;
   String kind=e.optString("detail");int club=num(obj(e,"team"));JSONObject stamp=obj(e,"time");
   int scorer=num(obj(e,"player")), assist=num(obj(e,"assist"));
   if(stamp==null||(club!=home&&club!=away)||scorer<=0)continue;
   int minute=stamp.optInt("elapsed",-1), extra=stamp.optInt("extra",0);
   if(minute<1||minute>130||extra<0||extra>30)continue;
   String id=club+":"+scorer+":"+minute+":"+extra;
   String scorerName=label(obj(e,"player")), assistName=label(obj(e,"assist"));
   if(scorer==player&&("Normal Goal".equals(kind)||"Penalty".equals(kind)))result.events.add(new FennecsFixturePlan.Event("g:"+id,"But · "+(scorerName.isEmpty()?result.playerLabel:scorerName),minute,extra));
   if(assist==player&&scorer!=assist&&"Normal Goal".equals(kind))result.events.add(new FennecsFixturePlan.Event("a:"+id,"Passe décisive · "+(assistName.isEmpty()?result.playerLabel:assistName),minute,extra));
  }
  JSONArray teamsStats=row.optJSONArray("players");
  if(result.finished()&&teamsStats!=null)for(int n=0;n<Math.min(teamsStats.length(),2);n++){
   JSONObject t=teamsStats.optJSONObject(n);int club=num(obj(t,"team")); if(t==null||(club!=home&&club!=away))continue;
   JSONArray players=t.optJSONArray("players"); if(players==null)continue;
   for(int j=0;j<Math.min(players.length(),60);j++){
    JSONObject v=players.optJSONObject(j);if(num(obj(v,"player"))!=player)continue;
    String subject=label(obj(v,"player"));if(!subject.isEmpty())result.playerLabel=subject;
    JSONArray stat=v.optJSONArray("statistics");
    JSONObject game=stat==null?null:obj(stat.optJSONObject(0),"games");
    if(game==null||game.optInt("minutes",0)<=0)continue;
    String rating=game.optString("rating","");
    if(rating.matches("(?:[1-9](?:[.,][0-9]{1,2})?|10(?:[.,]0{1,2})?)"))result.rating=rating.replace('.',',');
   }
  }
  return result;
 }
 private static JSONObject obj(JSONObject o,String k){return o==null?null:o.optJSONObject(k);}
 private static int num(JSONObject o){return o==null?0:o.optInt("id",0);}
 private static boolean in(JSONArray l,int id){
  if(l!=null)for(int j=0;j<Math.min(l.length(),40);j++)if(num(obj(l.optJSONObject(j),"player"))==id)return true;
  return false;
 }
 private static String label(JSONObject o){
  if(o==null)return "";
  String name=o.optString("name","").replaceAll("[\\p{Cc}\\p{Cf}]","").trim();
  return name.substring(0,Math.min(50,name.length()));
 }
}
