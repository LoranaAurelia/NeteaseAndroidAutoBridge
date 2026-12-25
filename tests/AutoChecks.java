package io.github.neteaseaa.bridge;
import java.util.Arrays;
public class AutoChecks {
 public static void main(String[] args)throws Exception {
    for(String path:args){
        String[] map=AutoDex.resolve(path);
        String expected=path.contains("18.2.664664") ?
                "ocg cae clv agen b a e bey k oem b agas a ocb g ayq c ocd e f odl k ewi dsl b" :
                path.contains("17.4.663054") ?
                "mws bur cft afax b a d bbl j mzk b aexf a mwp e avv c mwt e f mye l eqa dmc b" : null;
        if(expected!=null&&!Arrays.equals(map,expected.split(" ")))throw new AssertionError(Arrays.toString(map));
        System.out.println(Arrays.toString(map));
    }
 }
}
