package io.github.neteaseaa.bridge;

public final class CardChecks {
    private static void check(boolean ok) { if(!ok) throw new AssertionError(); }
    public static void main(String[] args) {
        var lines=LyricParser.parse("[00:01.0]one\n[00:03.20]two\n[00:07.000]three",
                "[00:01.000]一\n[00:03.300]二\n[00:07]三");
        int i=LyricParser.currentIndex(lines,3200);
        check(i==1 && lines.get(i-1).text.equals("one") && lines.get(i+1).text.equals("three"));
        check(lines.get(i).translation.equals("二"));
        check(LyricParser.currentIndex(lines,3199)==0);
        check(LyricParser.currentIndex(lines,7000)==2);
        check(LyricParser.currentIndex(lines,1800)==0);
        check(LyricParser.parse("纯音乐，请欣赏","").isEmpty());
        check(LyricParser.parse("[00:05]a","[00:07]b").get(0).translation.isEmpty());
        check(LyricParser.parse("[00:05]<00:05.2>now","").get(0).text.equals("now"));
        check(LyricParser.formatTime(232000).equals("3:52"));
        check(!LyricParser.hasLyrics(LyricParser.parse("[00:00]纯音乐，请欣赏！","")));
        check(!LyricParser.hasLyrics(LyricParser.parse("[00:00]暂无歌词","")));
        check(!LyricParser.hasLyrics(LyricParser.parse("[00:00]Instrumental","")));
        check(LyricParser.hasLyrics(lines));
        CardMode mode=new CardMode();
        mode.configure(535);
        mode.track("one");
        check(!mode.showLyrics(true));
        mode.choose(true);
        mode.track("two");
        check(mode.showLyrics(false));
        mode.configure(535|CardMode.AUTO);
        check(!mode.showLyrics(false));
        check(mode.showLyrics(true));
        mode.choose(false);
        mode.track("two");
        mode.configure(279|CardMode.AUTO);
        check(!mode.showLyrics(true));
        mode.track("three");
        check(mode.showLyrics(true));
        mode.track("four");
        check(!mode.showLyrics(false));
        mode.choose(true);
        check(mode.showLyrics(false));
        mode.track("five");
        check(!mode.showLyrics(false));
        mode.configure(279);
        check(mode.showLyrics(false));
        mode.reset();
        check(!mode.showLyrics(true));
        System.out.println("Lyric and card mode checks passed");
    }
}
