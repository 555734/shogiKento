package com.presentsoft.shogi3minutes;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

/**
 * The imported records, kept in app-private storage as their original text so that they are parsed
 * again (with the current parser) on every load. Duplicate games are detected by fingerprint.
 */
final class KifuLibrary {
 private static final int MAGIC=0x4B494655,VERSION=1;   // "KIFU"

 static final class Entry {
  final long added,serial;final String text;final KifuParser.Game game;private final long sortKey;
  Entry(long added,long serial,KifuParser.Game game){this.added=added;this.serial=serial;this.game=game;this.text=game.text;sortKey=game.dateKey!=0?game.dateKey:importKey(added);}
  /** Sort key: the game date, or (for undated records) the import time in the same yyyyMMddHHmmss shape. */
  long sortKey(){return sortKey;}
 }

 static final class AddResult {
  int added,duplicates,rejected;
  final List<Entry> entries=new ArrayList<>();
 }

 final File file;
 private final ArrayList<Entry> entries=new ArrayList<>();
 private final HashSet<String> fingerprints=new HashSet<>();
 private long nextSerial;

 KifuLibrary(File file){this.file=file;}

 synchronized List<Entry> entries(){return new ArrayList<>(entries);}
 synchronized int size(){return entries.size();}

 /** Parses text (one or many games) and adds every new game. */
 AddResult add(String text,long now){
  KifuParser.Batch batch=KifuParser.parseAll(text);   // parsed outside the lock: the UI thread may read meanwhile
  AddResult result=new AddResult();result.rejected=batch.rejected;
  synchronized(this){
   for(KifuParser.Game g:batch.games){
    if(!fingerprints.add(g.fingerprint)){result.duplicates++;continue;}
    Entry e=new Entry(now,nextSerial++,g);entries.add(e);result.entries.add(e);result.added++;
   }
  }
  return result;
 }
 synchronized boolean remove(Entry e){
  if(!entries.remove(e))return false;fingerprints.remove(e.game.fingerprint);return true;
 }
 synchronized void clear(){entries.clear();fingerprints.clear();}

 /** Reads the stored records. A missing file is an empty library. */
 void load()throws IOException{
  ArrayList<Entry> read=new ArrayList<>();HashSet<String> seen=new HashSet<>();long serial=0;
  if(file.exists())try(DataInputStream in=new DataInputStream(new BufferedInputStream(new FileInputStream(file)))){
   if(in.readInt()!=MAGIC)throw new IOException("棋譜データの形式が違います");
   int version=in.readInt();if(version>VERSION)throw new IOException("新しい版の棋譜データです");
   int count=in.readInt();
   for(int i=0;i<count;i++){
    long added=in.readLong();int length=in.readInt();if(length<0||length>8_000_000)throw new IOException("棋譜データが壊れています");
    byte[] bytes=new byte[length];in.readFully(bytes);
    KifuParser.Game g=KifuParser.parse(new String(bytes,StandardCharsets.UTF_8));
    if(g!=null&&seen.add(g.fingerprint))read.add(new Entry(added,serial++,g));
   }
  }
  synchronized(this){entries.clear();fingerprints.clear();entries.addAll(read);fingerprints.addAll(seen);nextSerial=serial;}
 }
 /** Snapshot of the stored form; write it with {@link #write(byte[])} (may run off the UI thread). */
 synchronized byte[] serialize()throws IOException{
  ByteArrayOutputStream bytes=new ByteArrayOutputStream();
  try(DataOutputStream out=new DataOutputStream(bytes)){
   out.writeInt(MAGIC);out.writeInt(VERSION);out.writeInt(entries.size());
   for(Entry e:entries){byte[] text=e.text.getBytes(StandardCharsets.UTF_8);out.writeLong(e.added);out.writeInt(text.length);out.write(text);}
  }
  return bytes.toByteArray();
 }
 void write(byte[] data)throws IOException{
  File tmp=new File(file.getPath()+".tmp");
  try(FileOutputStream out=new FileOutputStream(tmp)){out.write(data);out.getFD().sync();}
  if(!tmp.renameTo(file)){if(!file.delete()||!tmp.renameTo(file))throw new IOException("棋譜データを保存できません");}
 }
 void save()throws IOException{write(serialize());}

 static long importKey(long millis){
  Calendar c=Calendar.getInstance();c.setTimeInMillis(millis);
  return ((((c.get(Calendar.YEAR)*100L+c.get(Calendar.MONTH)+1)*100+c.get(Calendar.DAY_OF_MONTH))*100+c.get(Calendar.HOUR_OF_DAY))*100+c.get(Calendar.MINUTE))*100+c.get(Calendar.SECOND);
 }
}
