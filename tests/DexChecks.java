package io.github.neteaseaa.bridge;
import java.util.Arrays;
public class DexChecks {
 public static void main(String[] args) throws Exception {
  for(String path:args) {
    String[] found=CloudDex.resolve(path);
    System.out.println(path+" "+Arrays.toString(found));
    if(!found[0].contains("MainProcessPlayService|onMetadataChanged|") ||
       !found[1].contains("LyricInfo|setRawData|"))throw new AssertionError();
  }
 }
}
