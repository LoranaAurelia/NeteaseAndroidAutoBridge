package io.github.neteaseaa.bridge;

import java.io.*;
import java.util.*;
import java.util.zip.*;

/** Locate AA's media page by the pair of Compose test tags and the page lambda's call shape. */
final class AutoDex {
    private final byte[] b;
    private final int strings,types,proto,fields,methods;
    private final String[] text;
    private int h(int p){return (b[p]&255)|((b[p+1]&255)<<8);}
    private int u(int p){return h(p)|(h(p+2)<<16);}
    private int cursor;
    private int leb(){
        int n=0;
        for(int shift=0;shift<35;shift+=7){
            int x=b[cursor++]&255;
            n|=(x&127)<<shift;
            if(x<128)return n;
        }
        throw new IllegalArgumentException("ULEB");
    }
    private AutoDex(byte[] data){
        b=data; strings=u(60); types=u(68); proto=u(76); fields=u(84); methods=u(92);
        text=new String[u(56)];
    }
    private String str(int n){
        if(text[n]!=null)return text[n];
        int start=u(strings+4*n);
        while(b[start++]<0){}
        int end=start;
        while(b[end]!=0)end++;
        return text[n]=new String(b,start,end-start,java.nio.charset.StandardCharsets.UTF_8);
    }
    private String type(int id){return str(u(types+4*id));}
    private String cls(int m){return type(h(methods+m*8));}
    private String method(int m){return str(u(methods+m*8+4));}
    private String ret(int m){return type(u(proto+12*h(methods+8*m+2)+4));}
    private String[] params(int m){
        int off=u(proto+12*h(methods+8*m+2)+8);
        String[] result=new String[off==0?0:u(off)];
        for(int i=0;i<result.length;i++) result[i]=type(h(off+4+2*i));
        return result;
    }
    private static String javaName(String s){return s.substring(1,s.length()-1).replace('/','.');}
    private interface Visitor {void accept(int m,int code);}
    private void visit(String owner,Visitor visitor){
        for(int i=0;i<u(96);i++){
            int def=u(100)+i*32;
            if(owner!=null&&!owner.equals(type(u(def))))continue;
            cursor=u(def+24);
            if(cursor==0)continue;
            int nf=leb()+leb(),direct=leb(),virtual=leb();
            for(int j=0;j<nf;j++){leb();leb();}
            for(int count:new int[]{direct,virtual}){
                int id=0;
                for(int j=0;j<count;j++){
                    id+=leb();leb();int code=leb();
                    if(code!=0 && "invoke".equals(method(id)))visitor.accept(id,code);
                }
            }
        }
    }
    private int end(int code){return code+16+u(code+12)*2;}
    private boolean tags(int code){
        boolean player=false,suggestions=false;
        for(int p=code+16;p+4<=end(code);p+=2){
            int op=b[p]&255;
            if(op!=26 && op!=27) continue;
            int id=op==26?h(p+2):u(p+2);
            if(id<0||id>=text.length)continue;
            player|="mediaPlayerCard".equals(str(id));
            suggestions|="mediaSuggestionsCard".equals(str(id));
        }
        return player&&suggestions;
    }

    // Result fields are descriptors until the entire mapping has been validated.
    private void page(int code,String[] map){
        for(int p=code+16;p+4<=end(code);p+=2){
            int op=b[p]&255,id=h(p+2);
            if(op==0x1f && id<u(64) && map[1]==null && (b[p+1]&255)>=12 && !"Ljava/lang/Integer;".equals(type(id)))
                map[1]=type(id);
            if(op>=0x52 && op<=0x58 && id<u(80)){
                int f=fields+id*8;
                String owner=type(h(f)),kind=type(h(f+2)),name=str(u(f+4));
                if(owner.equals(map[0])){
                    if("I".equals(kind)&&map[4]==null)map[4]=name;
                    else if("I".equals(kind)&&map[5]==null)map[5]=name;
                    if("Ljava/util/List;".equals(kind))map[6]=name;
                    if(kind.equals(map[7]))map[8]=name;
                }else if("Landroid/content/ComponentName;".equals(kind)){map[9]=owner;map[10]=name;}
            }
            if(op==0x62 && id<u(80)){
                int f=fields+id*8;
                if(h(f)==h(f+2)){map[11]=type(h(f));map[12]=str(u(f+4));}
            }
        }
    }
    private void find(String[] map){
        visit(null,(m,c)->{
            if(!tags(c))return;
            if(map[0]!=null)throw new IllegalArgumentException("multiple pagers");
            map[13]=cls(m);
            for(int p=c+16;p+4<=end(c);p+=2){
                int op=b[p]&255,id=h(p+2);
                if(op==0x62 && id<u(80)){
                    int f=fields+id*8;
                    if(type(h(f)).equals(map[2]))map[14]=str(u(f+4));
                }
                if(id>=u(88))continue;
                if(op==0x76 && method(id).equals("<init>")){
                    String[] a=params(id);
                    if((a.length==15||a.length==16) && a[0].equals("I")&&a[1].equals("I")
                            && a[2].equals("F")&&a[a.length-12].equals("Ljava/util/List;")){
                        map[0]=cls(id);map[3]=a[a.length-7];map[7]=a[a.length-6];
                    }
                }
                if(op==0x71 && map[2]==null){
                    String[] a=params(id);
                    if(a.length==2&&a[1].equals("F")&&a[0].equals(ret(id))){
                        map[2]=a[0];map[15]=cls(id);map[16]=method(id);
                        for(int i=0;i<u(80);i++){
                            int f=fields+i*8;
                            if(type(h(f)).equals(map[2]))map[14]=str(u(f+4));
                        }
                    }
                }
            }
        });
        if(map[0]==null)return;
        visit(map[0],(m,c)->page(c,map));
        visit(null,(m,c)->{
            for(int p=c+16;p+4<=end(c);p+=2){
                if((b[p]&255)!=0x76)continue;
                int id=h(p+2);
                if(id>=u(88)||!cls(id).equals(map[13])||!method(id).equals("<init>"))continue;
                map[17]=cls(m);
                for(int k=c+16;k+4<=end(c);k+=2){
                    int op=b[k]&255,n=h(k+2);
                    if(op==0x54&&n<u(80)){
                        int f=fields+8*n;
                        if(!type(h(f)).equals(map[17]))continue;
                        if(type(h(f+2)).equals(map[7]))map[18]=str(u(f+4));
                        if(map[18]!=null&&map[19]==null&&!type(h(f+2)).equals(map[7])
                                && op==0x54 && (b[k+1]&15)==9){
                            map[19]=str(u(f+4));map[20]=type(h(f+2));
                        }
                    }
                    if(op==0x6e&&n<u(88)&&cls(n).equals(map[20])&&map[21]==null){
                        map[21]=method(n);map[22]=ret(n);
                    }
                }
            }
        });
    }
    private void interop(String[] map){
        for(int i=0;i<u(88);i++){
            if(!ret(i).equals("V")) continue;
            int a=u(proto+12*h(methods+8*i+2)+8);
            if(a==0||u(a)!=6)continue;
            if(Arrays.equals(params(i),new String[]{map[3],map[2],map[3],map[1],"I","I"})){
                if(map[23]!=null&&!map[23].equals(cls(i)))throw new IllegalArgumentException("ambiguous AndroidView");
                map[23]=cls(i);map[24]=method(i);
            }
        }
    }
    static String[] resolve(String path)throws IOException{
        String[] map=new String[25];
        try(ZipFile apk=new ZipFile(path)){
            for(int pass=0;pass<2;pass++){
                Enumeration<? extends ZipEntry> entries=apk.entries();
                while(entries.hasMoreElements()){
                    ZipEntry entry=entries.nextElement();
                    if(!entry.getName().matches("classes[0-9]*[.]dex")||entry.getSize()<112
                            ||entry.getSize()>32*1024*1024) continue;
                    byte[] data=new byte[(int)entry.getSize()];
                    try(DataInputStream in=new DataInputStream(apk.getInputStream(entry))){in.readFully(data);}
                    AutoDex dex=new AutoDex(data);
                    if(pass==0){
                        dex.find(map);
                        if(map[0]!=null)break;
                    }else dex.interop(map);
                }
                if(map[0]==null)throw new IOException("missing AA pager");
            }
        }
        for(int i=0;i<map.length;i++){
            if(map[i]==null)throw new IOException("missing AA field "+i+" "+Arrays.toString(map));
            if(map[i].startsWith("L") && map[i].endsWith(";"))map[i]=javaName(map[i]);
        }
        return map;
    }
}
