package io.github.neteaseaa.bridge;

import java.io.*;
import java.util.*;
import java.util.zip.*;

/** Read only DEX method/type tables, one file at a time. No app classes initialized. */
final class CloudDex {
    private final byte[] bytes;
    private final int strings, types, protos;
    private CloudDex(byte[] data) {
        bytes=data;
        strings=i32(60); types=i32(68); protos=i32(76);
    }
    private int u16(int p){return (bytes[p]&255)|((bytes[p+1]&255)<<8);}
    private int i32(int p){return u16(p)|(u16(p+2)<<16);}
    private String string(int n){
        int p=i32(strings+n*4);
        while(bytes[p++]<0) {}
        int end=p;
        while(bytes[end]!=0)end++;
        return new String(bytes,p,end-p,java.nio.charset.StandardCharsets.UTF_8);
    }
    private String type(int n){return string(i32(types+n*4));}
    private static String name(String t){return t.substring(1,t.length()-1).replace('/','.');}

    private void scan(Map<String,Set<String>> methods,Set<String> candidates){
        int offset=i32(92), count=i32(88);
        for(int n=0;n<count;n++){
            int p=offset+n*8;
            String method=string(i32(p+4));
            switch(method){
                case "onMetadataChanged": case "setRawData": case "getLrc":
                case "getLrcTranslateLyric": case "getRawData": case "getMusicId":
                case "getPlayingMusicInfoFilterId": case "getOuterData": case "getPlayingMusicInfo": case "getCurrentMusic": break;
                default: continue;
            }
            String owner=type(u16(p));
            if(!owner.startsWith("L") || owner.startsWith("Landroid/"))continue;
            int proto=protos+12*u16(p+2), params=i32(proto+8);
            String result=type(i32(proto+4));
            if(params==0){
                methods.computeIfAbsent(owner,k->new HashSet<>()).add(method+":"+result);
            } else if(i32(params)==1 && result.equals("V")
                    && (method.equals("onMetadataChanged")||method.equals("setRawData"))){
                String arg=type(u16(params+4));
                if(arg.startsWith("L"))candidates.add(owner+"|"+method+"|"+arg);
            }
        }
    }
    static String[] resolve(String... paths) throws IOException {
        Map<String,Set<String>> methods=new HashMap<>();
        Set<String> candidates=new HashSet<>();
        for(String path:paths) try(ZipFile apk=new ZipFile(path)){
            Enumeration<? extends ZipEntry> entries=apk.entries();
            while(entries.hasMoreElements()){
                ZipEntry entry=entries.nextElement();
                if(!entry.getName().matches("classes[0-9]*[.]dex") || entry.getSize()<112 ||
                        entry.getSize()>32*1024*1024)continue;
                byte[] dex=new byte[(int)entry.getSize()];
                try(DataInputStream stream=new DataInputStream(apk.getInputStream(entry))){
                    stream.readFully(dex);
                }
                if(dex[0]=='d' && dex[1]=='e' && dex[2]=='x' && dex[3]==10)
                    new CloudDex(dex).scan(methods,candidates);
            }
        }
        String[] result={"",""};
        int[] hits={0,0};
        for(String candidate:candidates){
            String[] fields=candidate.split("[|]");
            Set<String> owner=methods.getOrDefault(fields[0],Collections.emptySet());
            Set<String> arg=methods.getOrDefault(fields[2],Collections.emptySet());
            int slot;
            if(fields[1].equals("setRawData")){
                if(!owner.contains("getRawData:"+fields[2]) || !owner.contains("getMusicId:J")
                        || !arg.contains("getLrc:Ljava/lang/String;")
                        || !arg.contains("getLrcTranslateLyric:Ljava/lang/String;"))continue;
                slot=1;
            }else{
                if(!owner.contains("getPlayingMusicInfoFilterId:J")
                        || owner.stream().noneMatch(m->m.startsWith("getCurrentMusic:") ||
                        m.startsWith("getPlayingMusicInfo:"))) continue;
                slot=0;
            }
            hits[slot]++;
            result[slot]=name(fields[0])+"|"+fields[1]+"|"+name(fields[2]);
        }
        for(int i=0;i<2;i++)if(hits[i]!=1) result[i]="";
        return result;
    }
}
