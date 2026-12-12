package com.faouzi.tv.data;

import java.util.ArrayList;
import java.util.List;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

final class FennecsFixturePlan {
 static final long M=60_000L, PRE=25*M, POST=160*M, CADENCE=3*M;
 private FennecsFixturePlan(){}
 static boolean active(long now,long kickoff){return kickoff>0&&now>0&&now<kickoff+POST;}
 static boolean verifyTime(long selected,long provider){return selected>0&&provider>0&&Math.abs(selected-provider)<=5*M;}
 static long next(long now,long kickoff,long last,boolean enabled){
  if(!enabled||!active(now,kickoff)||last>now)return 0;
  return Math.max(Math.max(now,kickoff-PRE),last+CADENCE);
 }
 static final class Match {
  long kickoff; String status="", name="", playerLabel="", rating=null; boolean named,automaticallyScheduled;
  int minute=-1;
  final List<Event> events=new ArrayList<>();
  final Map<Integer,String> notes=new LinkedHashMap<>();
  boolean live(){return status.equals("1H")||status.equals("2H")||status.equals("ET");}
  boolean finished(){return status.equals("FT")||status.equals("AET")||status.equals("PEN");}
 }
 static final class Event {
  final String id, description;
  final int minute, extra;
  Event(String id,String description,int minute,int extra){
   this.id=id;this.description=description;this.minute=minute;this.extra=extra;
  }
 }
 static List<String> accept(long now,Match f, boolean mute, boolean baseline,
      boolean observedLive, Set<String> seen) {
  List<String> out=new ArrayList<>();
  if(f.status.equals("NS")&&now<f.kickoff&&now>=f.kickoff-PRE){
   if(f.named&&seen.add("r")&&!mute)out.add("Coup d’envoi à venir · joueur annoncé sur la feuille de match");
   if(f.automaticallyScheduled&&now>=f.kickoff-10*M&&!seen.contains("r")&&seen.add("team")&&!mute)
    out.add("Match d’une équipe suivie · participation des joueurs non confirmée");
  }
  for(Event e:f.events){
   int age=f.minute-e.minute;
   if(seen.add(e.id)&&!mute&&!baseline&&f.live()&&e.extra==0&&age>=0&&age<=2)out.add(e.description);
  }
  if(f.rating!=null&&f.finished()&&seen.add("n")&&!mute&&!baseline&&observedLive)
   out.add("Note API-Football : "+f.rating+" sur 10");
  if(f.finished())for(Map.Entry<Integer,String> note:f.notes.entrySet())
   if(seen.add("n:"+note.getKey())&&!mute&&!baseline&&observedLive)out.add("Note API-Football · "+note.getValue()+" sur 10");
  return out;
 }
}
