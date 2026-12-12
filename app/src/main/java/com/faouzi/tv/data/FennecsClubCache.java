package com.faouzi.tv.data;
import android.content.SharedPreferences;
import java.util.ArrayList;
import java.util.List;

final class FennecsClubCache {
 private FennecsClubCache(){}
 static int[] clubs(SharedPreferences st){
  if(FennecsAutoStore.enabled(st))return FennecsAutoStore.teams(st);
  try{return FennecsClubRotation.clubs(st.getString("clubs",st.getInt("club",0)>0?Integer.toString(st.getInt("club",0)):""));}
  catch(IllegalArgumentException ex){return new int[0];}
 }
 static String key(int club,String suffix){return "club-"+club+"-"+suffix;}
 static void clear(SharedPreferences st,SharedPreferences.Editor edit){
  for(int club:clubs(st)){
   for(String field:new String[]{"fixture","kick","tried","observed"})edit.remove(key(club,field));
  }
  edit.remove("lastDiscovery");
 }
 static FennecsClubRotation.Next next(SharedPreferences st,long now,int[] clubs){
  List<FennecsClubRotation.Entry> list=new ArrayList<>();
  int recent=st.getInt("lastClosed",0);
  for(int club:clubs){
   int id=st.getInt(key(club,"fixture"),0);
   list.add(new FennecsClubRotation.Entry(club,id==recent?0:id,st.getLong(key(club,"kick"),0),
        st.getLong(key(club,"tried"),0),st.getLong(key(club,"observed"),0)));
  }
  return FennecsClubRotation.next(now,st.getLong("lastDiscovery",0),list);
 }
}
