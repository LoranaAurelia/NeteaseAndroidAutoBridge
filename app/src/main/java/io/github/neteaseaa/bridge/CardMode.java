package io.github.neteaseaa.bridge;

/** Share the current track's manual choice across AA layout rebuilds. */
final class CardMode {
    static final int AUTO=1<<10;
    private boolean automatic, manualLyrics;
    private String track="";
    private Boolean override;

    void configure(int style){
        boolean enabled=(style&AUTO)!=0;
        if(enabled!=automatic)override=null;
        automatic=enabled;
    }
    void track(String key){
        if(key.isEmpty() || key.equals(track))return;
        track=key;
        override=null;
    }
    void choose(boolean lyrics){
        if(automatic)override=lyrics;
        else manualLyrics=lyrics;
    }
    boolean showLyrics(boolean available){
        if(!automatic)return manualLyrics;
        return override!=null?override:available;
    }
    void reset(){
        track="";
        manualLyrics=false;
        override=null;
    }
}
