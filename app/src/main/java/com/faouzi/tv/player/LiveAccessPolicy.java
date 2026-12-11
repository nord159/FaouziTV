package com.faouzi.tv.player;
/** Un refus du fournisseur n'est pas une coupure réseau : jamais de relance automatique. */
final class LiveAccessPolicy {
 static boolean refused(int http){return http==401||http==403;}
 static String message(int http){
  if(!refused(http))return "";
  return "La source refuse l’accès ("+http+"). Vérifie ton accès ou choisis une autre qualité disponible.";
 }
 private LiveAccessPolicy(){}
}
