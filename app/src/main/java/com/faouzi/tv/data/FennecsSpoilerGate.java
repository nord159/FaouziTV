package com.faouzi.tv.data;

import java.text.Normalizer;
import java.util.Locale;

/**
 * Local to the app's own live player. A sample is a baseline when the app
 * starts or when any muted interval occurred since the last complete sample.
 */
final class FennecsSpoilerGate {
 private boolean muted;
 private long generation;
 private long completed = -1;

 synchronized boolean setDirect(boolean direct) {
  if (muted == direct) return false;
  muted = direct;
  generation++;
  return true;
 }

 static boolean knownNonFootball(String title,String description) {
  if(title==null||description==null||title.length()>300||description.length()>1000)return false;
  String t=normalize(title), d=normalize(description);
  String both=" "+t+" "+d+" ";
  for(String football:new String[]{"football","soccer","ligue 1","premier league","champions league","ligue des champions","can","bundesliga","serie a","la liga"})
   if(both.contains(" "+football+" "))return false;
  for(String other:new String[]{"tennis","rugby","formule 1","f1","motogp","basket","nba","handball","volley","cyclisme","athletisme","natation"})
   if(t.equals(other)||t.startsWith(other+" "))return true;
  return false;
 }
 private static String normalize(String s) {
  return Normalizer.normalize(s,Normalizer.Form.NFD).toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9 ]"," ").replaceAll(" +"," ").trim();
 }
 synchronized long start() { return generation; }
 synchronized boolean muted() { return muted; }
 synchronized boolean complete(long started) {
  boolean allow = !muted && started == generation && completed == generation;
  // A stale request cannot establish the resumed generation's baseline.
  if (started == generation) completed = generation;
  return allow;
 }
}
