package app.rinmado.palette;

import android.icu.text.Transliterator;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.nio.channels.FileChannel;

final class DictionaryTest {
    static void check(boolean condition, String note) {
        if (!condition) throw new AssertionError(note);
    }
    public static void main(String[] args) throws Exception {
        var engine = new Match(Transliterator.getInstance("Hiragana-Latin")::transliterate);
        var data = Files.readAllLines(Path.of("src/test/data/readings.txt"));
        var labels = data.stream().map(s -> s.split(" ")[0]).distinct().toList();
        ByteBuffer file;
        try (var input = FileChannel.open(Path.of("src/main/assets/readings.rmd"))) {
            file = input.map(FileChannel.MapMode.READ_ONLY, 0, input.size());
        }
        var dict = new ReadingDictionary(file);
        var fallbackIndex = labels.stream().map(s -> engine.indexApp(s,s,"","test",0)).toList();
        long start = System.nanoTime();
        var index = labels.stream().map(s -> engine.indexApp(s,s,"","test",0,dict)).toList();
        System.out.printf(Locale.ROOT,"Index 64 labels with dictionary: %.2f ms%n",(System.nanoTime()-start)/1e6);
        int before=0, count=0, top3=0, shortTop=0, shortCount=0;
        for (String row : data) {
            String[] pair = row.split(" ");
            String name = pair[0], q=pair[1];
            if (engine.find(fallbackIndex, q, 40).contains(name)) before++;
            var hits = engine.find(index,q,40);
            check(Set.copyOf(hits).size()==hits.size(),row);
            if (hits.contains(name)) count++;
            else System.out.println("Miss: "+row+" "+hits);
            if (engine.find(index,q,3).contains(name)) top3++;
            else System.out.println("Outside top three: "+row+" "+hits);
            if (engine.find(index,q.substring(0,3),3).contains(name)) shortTop++;
            shortCount+=engine.find(index,q.substring(0,2),100).size();
        }
        System.out.println("Fallback vs dictionary: "+before+" -> "+count+"/"+data.size()+"; top 3: "+top3+
            "; first 3 letters in top 3: "+shortTop+"; two letter hits: "+shortCount);
        check(dict.available() && before==26 && count==70 && top3>=67,"coverage");
        var fresh = Files.readAllLines(Path.of("src/test/data/extra-readings.txt"));
        int ok = 0;
        for (String row : fresh) {
            String[] pair = row.split(" ");
            var item = engine.indexApp(pair[0],pair[0],"","test",0,dict);
            if (engine.find(List.of(item),pair[1],1).contains(pair[0])) ok++;
            else System.out.println("Additional miss: "+row);
        }
        System.out.println("Additional coverage "+ok+"/"+fresh.size());
        check(ok == 20 && dict.available(),"additional readings");
        var sample = List.of(engine.indexApp("bridge","日本橋","","test",0,dict).withUsage(10),
            engine.indexApp("literal","Nippon","","test",0,dict),
            engine.indexApp("alias","テスト","nippon","test",0,dict),
            engine.index("file","日本橋","",1,1));
        check(engine.find(sample,"nippon",10).equals(List.of("literal","alias","bridge")),"precedence");
        check(engine.find(sample,"にっぽんばし",10).equals(List.of("bridge")),"second reading");
        check(!engine.find(sample,"n",10).contains("bridge"),"one-letter noise");
        check(engine.find(sample,"nihonbashi",10).equals(List.of("bridge")),"first reading");
        var truncated = file.duplicate();
        truncated.limit(8+file.getInt(4)*12);
        var broken = new ReadingDictionary(truncated);
        var fallback = engine.indexApp("bank","三井住友銀行","口座","test",0,broken);
        check(!broken.available() && engine.find(List.of(fallback),"mitsu",1).contains("bank"),"bad page");
        check(engine.find(List.of(fallback),"口座",1).contains("bank"),"retain alias");
        start = System.nanoTime();
        for (int i=0; i<1000; i++) engine.find(index, "mi", 40);
        System.out.printf(Locale.ROOT,"Warm search mean: %.3f ms%n",(System.nanoTime()-start)/1e9);
    }
}
