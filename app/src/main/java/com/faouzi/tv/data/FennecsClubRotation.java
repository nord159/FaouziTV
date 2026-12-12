package com.faouzi.tv.data;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

final class FennecsClubRotation {
 static final long M=60_000L, DISCOVERY_GAP=45*M, CLUB_GAP=240*M, CACHE_AGE=270*M;
 static final int CAP=3;
 private FennecsClubRotation(){}
 static int[] clubs(String value){
  if(value==null||value.trim().isEmpty())return new int[0];
  int[] ids=FennecsClubDiscovery.players(value);
  if(ids.length>CAP)throw new IllegalArgumentException("3 clubs maximum");
  return ids;
 }
 static final class Entry{
  final int club, fixture;final long kick, tried, observed;
  Entry(int club,int fixture,long kick,long tried,long observed){this.club=club;this.fixture=fixture;this.kick=kick;this.tried=tried;this.observed=observed;}
 }
 static final class Next{
  final long at;final int discover;final Entry select;
  Next(long at,int discover,Entry select){this.at=at;this.discover=discover;this.select=select;}
 }
 static Next next(long now,long lastDiscovery,List<Entry> items){
  if(now<=0||items.isEmpty()||items.size()>FennecsAutomaticRoster.TEAMS)return new Next(0,0,null);
  long due=Long.MAX_VALUE;
  int query=0;
  List<Entry> future=new ArrayList<>();
  for(Entry x:items){
   if(x.club<=0||x.tried>now)continue;
   long ready=Math.max(x.tried>0?x.tried+CLUB_GAP:now,lastDiscovery>0?lastDiscovery+DISCOVERY_GAP:now);
   if(ready<due||ready==due&&x.club<query){due=ready;query=x.club;}
   if(x.fixture>0&&x.observed>0&&x.observed<=now&&now-x.observed<=CACHE_AGE&&x.kick>now&&x.kick-now<=FennecsClubDiscovery.AGE)future.add(x);
  }
  future.sort(Comparator.comparingLong(x->x.kick));
  Entry match=future.isEmpty()?null:future.get(0);
  long matchAt=match==null?Long.MAX_VALUE:Math.max(now,match.kick-FennecsFixturePlan.PRE);
  if(matchAt<=due&&match!=null)return new Next(matchAt,0,match);
  return due==Long.MAX_VALUE?new Next(0,0,null):new Next(Math.max(now,due),query,null);
 }
}
