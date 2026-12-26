package io.github.neteaseaa.bridge;

/** Do not turn missing ratings into unlikes or carry them across songs. */
final class HeartState {
    private String key="";
    private Boolean last;
    private long validUntil;
    Boolean update(String track,Boolean rating,long now){
        if(track.isEmpty() || !track.equals(key)){
            key=track;
            last=null;
        }
        if(rating!=null){
            last=rating;
            validUntil=now+5000;
        }
        return now<validUntil?last:null;
    }
    long remaining(long now){return Math.max(0,validUntil-now);}
    static int priority(boolean playing,boolean paused,boolean star){
        return (playing?4:paused?2:0)+(star?1:0);
    }
}
