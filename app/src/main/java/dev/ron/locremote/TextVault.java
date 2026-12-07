package dev.ron.locremote;

import android.content.Context;
import android.content.SharedPreferences;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Base64;
import java.security.KeyStore;
import java.nio.charset.StandardCharsets;
import java.util.*;
import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;
import org.json.JSONObject;

final class TextVault {
 private static final String ALIAS="local_fire_remote_text_vault_v1";
 private final SharedPreferences prefs;
 TextVault(Context context){prefs=context.getSharedPreferences("encrypted_saved_text",Context.MODE_PRIVATE);}
 private SecretKey key(boolean create)throws Exception{
  KeyStore store=KeyStore.getInstance("AndroidKeyStore");store.load(null);
  if(store.containsAlias(ALIAS))return (SecretKey)store.getKey(ALIAS,null);
  if(!create)throw new java.io.IOException("Saved text key unavailable");
  KeyGenerator generator=KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES,"AndroidKeyStore");
  generator.init(new KeyGenParameterSpec.Builder(ALIAS,KeyProperties.PURPOSE_ENCRYPT|KeyProperties.PURPOSE_DECRYPT)
    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
    .setKeySize(256).setUserAuthenticationRequired(true)
    .setUserAuthenticationValidityDurationSeconds(60).build());
  return generator.generateKey();
 }
 private JSONObject read()throws Exception{
  String stored=prefs.getString("vault",null);if(stored==null)return new JSONObject();
  String[] parts=stored.split(":",-1);if(parts.length!=2)throw new java.io.IOException("Invalid vault");
  byte[] iv=Base64.decode(parts[0],Base64.NO_WRAP),data=Base64.decode(parts[1],Base64.NO_WRAP);
  Cipher cipher=Cipher.getInstance("AES/GCM/NoPadding");
  cipher.init(Cipher.DECRYPT_MODE,key(false),new GCMParameterSpec(128,iv));
  return new JSONObject(new String(cipher.doFinal(data),StandardCharsets.UTF_8));
 }
 private void write(JSONObject values)throws Exception{
  Cipher cipher=Cipher.getInstance("AES/GCM/NoPadding");
  cipher.init(Cipher.ENCRYPT_MODE,key(true));
  String encoded=Base64.encodeToString(cipher.getIV(),Base64.NO_WRAP)+":"+Base64.encodeToString(cipher.doFinal(values.toString().getBytes(StandardCharsets.UTF_8)),Base64.NO_WRAP);
  if(!prefs.edit().putString("vault",encoded).commit())throw new java.io.IOException("Save failed");
 }
 List<String> names()throws Exception{
  JSONObject values=read();List<String> names=new ArrayList<>();Iterator<String> it=values.keys();while(it.hasNext())names.add(it.next());Collections.sort(names,String.CASE_INSENSITIVE_ORDER);return names;
 }
 String load(String name)throws Exception{return read().optString(name,null);}
 void save(String name,String value)throws Exception{
  if(name.isEmpty()||name.length()>80||value.length()>4096)throw new IllegalArgumentException("Invalid text length");
  JSONObject values=read();if(!values.has(name)&&values.length()>=100)throw new java.io.IOException("Saved text limit reached");
  values.put(name,value);write(values);
 }
 void remove(String name)throws Exception{JSONObject values=read();values.remove(name);write(values);}
}
