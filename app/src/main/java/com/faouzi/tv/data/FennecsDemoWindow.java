package com.faouzi.tv.data;

final class FennecsDemoWindow {
 static final long DELAY=90_000L, TTL=5*60_000L;
 private FennecsDemoWindow() {}
 static boolean allows(long now,long due,long armed,boolean muted){
  return !muted && due>0 && due==armed && now>=due && now-due<=TTL;
 }
}
