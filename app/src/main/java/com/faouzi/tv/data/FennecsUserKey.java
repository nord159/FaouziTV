package com.faouzi.tv.data;

import android.os.Build;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Base64;
import java.nio.charset.StandardCharsets;
import java.security.KeyStore;
import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

final class FennecsUserKey {
 private static final String ALIAS="faouzitv-api-football-v1";
 private FennecsUserKey(){}
 private static SecretKey key(boolean create)throws Exception{
  if(Build.VERSION.SDK_INT<23)throw new IllegalStateException("AndroidKeyStore AES unavailable");
  KeyStore store=KeyStore.getInstance("AndroidKeyStore");store.load(null);
  if(!store.containsAlias(ALIAS)&&create){
   KeyGenerator g=KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES,"AndroidKeyStore");
   g.init(new KeyGenParameterSpec.Builder(ALIAS,KeyProperties.PURPOSE_ENCRYPT|KeyProperties.PURPOSE_DECRYPT)
     .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build());
   return g.generateKey();
  }
  return (SecretKey)store.getKey(ALIAS,null);
 }
 static String protect(String candidate)throws Exception{
  if(candidate==null||!candidate.matches("[A-Za-z0-9_-]{24,80}"))throw new IllegalArgumentException("Invalid key");
  Cipher c=Cipher.getInstance("AES/GCM/NoPadding");c.init(Cipher.ENCRYPT_MODE,key(true));
  return Base64.encodeToString(c.getIV(),Base64.NO_WRAP)+
    "."+Base64.encodeToString(c.doFinal(candidate.getBytes(StandardCharsets.US_ASCII)),Base64.NO_WRAP);
 }
 static String read(String protectedKey)throws Exception{
  String[] parts=protectedKey.split("[.]",-1);if(parts.length!=2||protectedKey.length()>500)return "";
  SecretKey key=key(false);if(key==null)return "";
  Cipher c=Cipher.getInstance("AES/GCM/NoPadding");
  c.init(Cipher.DECRYPT_MODE,key,new GCMParameterSpec(128,Base64.decode(parts[0],Base64.NO_WRAP)));
  return new String(c.doFinal(Base64.decode(parts[1],Base64.NO_WRAP)),StandardCharsets.US_ASCII);
 }
}
