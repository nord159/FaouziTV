package com.faouzi.tv.data;

import android.content.SharedPreferences;

final class FennecsAutoStore {
 private FennecsAutoStore(){}
 static boolean enabled(SharedPreferences st){return st.getBoolean("autoAlgeria",false)&&st.contains("key");}
 static int[] teams(SharedPreferences st){return FennecsAutomaticRoster.numbers(st.getString("autoTeams",""),FennecsAutomaticRoster.TEAMS);}
 static int[] players(SharedPreferences st){return FennecsAutomaticRoster.numbers(st.getString("autoPlayers",""),FennecsAutomaticRoster.PLAYERS);}
 static int selection(SharedPreferences st){return st.getInt("autoSelection",0);}
 static void reset(SharedPreferences.Editor edit){
  for(String key:new String[]{"autoSelection","autoTeams","autoPlayers","autoCursor","autoPending","autoRosterAt"})
   edit.remove(key);
 }
 static FennecsAutomaticRoster.Step step(SharedPreferences st,long now){
  if(!enabled(st))return null;
  int[] listed=players(st);
  int selection=selection(st), cursor=st.getInt("autoCursor",0), pending=st.getInt("autoPending",0);
  long rosterAt=st.getLong("autoRosterAt",0);
  if(selection>0&&listed.length>0&&rosterAt>0&&now>=rosterAt+FennecsAutomaticRoster.REFRESH)
   return new FennecsAutomaticRoster.Step("roster",selection,"/players/squads?team="+selection);
  if(teams(st).length>=FennecsAutomaticRoster.TEAMS)return null;
  return FennecsAutomaticRoster.step(selection,listed,cursor,pending);
 }
 static long next(SharedPreferences st,long now){
  if(!enabled(st))return 0;
  FennecsAutomaticRoster.Step work=step(st,now);
  if(work==null){
   long roster=st.getLong("autoRosterAt",0);return roster>0?roster+FennecsAutomaticRoster.REFRESH:0;
  }
  long day=now/86_400_000L;
  long at=Math.max(now,st.getLong("autoLast",0)+FennecsAutomaticRoster.GAP);
  if(!FennecsAutomaticRoster.fitsBudget(st.getLong("autoDay",-1)==day?st.getInt("autoCount",0):0,
    st.getLong("day",-1)==day?st.getInt("count",0):0))at=Math.max(at,(day+1)*86_400_000L);
  return at;
 }
 static void started(SharedPreferences st,SharedPreferences.Editor edit,long now){
  long day=now/86_400_000L;
  int used=st.getLong("autoDay",-1)==day?st.getInt("autoCount",0):0;
  edit.putLong("autoLast",now).putLong("autoDay",day).putInt("autoCount",used+1);
 }
 static Object read(String raw,FennecsAutomaticRoster.Step step)throws Exception{
  switch(step.kind){
   case "selection":return FennecsAutomaticRoster.selection(raw);
   case "roster":return FennecsAutomaticRoster.roster(raw,step.id);
   case "association":return FennecsAutomaticRoster.unambiguousAssociation(raw,0);
   case "verify":return FennecsAutomaticRoster.verifiedClub(raw,step.id);
   default:return null;
  }
 }
 static Object read(String raw,FennecsAutomaticRoster.Step step,int selection)throws Exception{
  if("association".equals(step.kind))return FennecsAutomaticRoster.unambiguousAssociation(raw,selection);
  return read(raw,step);
 }
 static void apply(SharedPreferences st,FennecsAutomaticRoster.Step step,Object answer,long now){
  if(answer==null)return;
  SharedPreferences.Editor edit=st.edit();
  switch(step.kind){
   case "selection":
    int selection=(Integer)answer;if(selection<=0)return;
    edit.putInt("autoSelection",selection);break;
   case "roster":
    int[] listed=(int[])answer;if(listed.length==0)return;
    FennecsClubCache.clear(st,edit);
    edit.putString("autoPlayers",FennecsAutomaticRoster.ids(listed)).putString("autoTeams",Integer.toString(step.id))
      .putLong("autoRosterAt",now).putInt("autoCursor",0).remove("autoPending");
    break;
   case "association":
    int candidate=(Integer)answer;
    for(int id:teams(st))if(id==candidate)candidate=0;
    if(candidate>0)edit.putInt("autoPending",candidate);
    else edit.putInt("autoCursor",st.getInt("autoCursor",0)+1);
    break;
   case "verify":
    if((Boolean)answer){
     int[] old=teams(st);
     if(old.length<FennecsAutomaticRoster.TEAMS)
      edit.putString("autoTeams",FennecsAutomaticRoster.ids(old)+" "+step.id);
    }
    edit.remove("autoPending").putInt("autoCursor",st.getInt("autoCursor",0)+1);break;
   default:return;
  }
  edit.commit();
 }
}
