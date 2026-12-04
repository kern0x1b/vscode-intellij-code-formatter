package sample.profile;

import java.io.Closeable;
import java.io.IOException;
import static java.util.stream.Collectors.joining;
import static java.util.Objects.*;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Exercises the Java syntax the formatter has to handle; used to record which platform classes are needed.
 * @param <T> element type
 */
@SuppressWarnings({"unchecked","rawtypes"})
public abstract class Sample<T extends Comparable<T>> implements Closeable,Comparable<Sample<T>> {
    private static final int LIMIT=10;
    private final Map<String,List<? extends T>> index=new HashMap<>();
    @Deprecated(since="1",forRemoval=false) protected volatile int counter;
    static{ System.out.println("static init"); }
    { counter=1; }

    public enum Kind { ONE("1"),TWO("2"){ @Override String label(){ return "two"; } };
        private final String code; Kind(String code){ this.code=code; } String label(){ return code; } }

    public record Pair<A,B>(A first,B second) { public Pair { if(first==null) throw new IllegalArgumentException("first"); } }

    public sealed interface Shape permits Circle,Square {}
    public record Circle(double r) implements Shape {}
    public record Square(double s) implements Shape {}

    @FunctionalInterface interface Visitor<R> { R visit(Object o) throws IOException; }

    public <R> List<R> map(List<? extends T> in,Function<? super T,? extends R> f){
        List<R> out=new ArrayList<>(in.size());
        for(T t:in){out.add(f.apply(t));}
        return out;
    }

    int describe(Object o){
        return switch(o){
            case Integer i when i>0 -> i;
            case String s -> s.length();
            case Shape sh -> sh instanceof Circle c ? (int)c.r() : 0;
            default -> -1;
        };
    }

    String text(){
        String block = """
            hello
              "world"
            """;
        label:
        for(int i=0;i<LIMIT;i++){
            switch(i){ case 1: continue label; case 2: break label; default: break; }
            if(i%2==0&&i>3||i==7) { counter+=i; } else if(i<0) { counter--; } else { counter=i<<2; }
            while(counter>100) counter/=2;
            do { counter++; } while(counter<5);
        }
        try(var c=this){ c.close(); }catch(IOException|RuntimeException e){ throw new IllegalStateException(e); }finally{ counter=0; }
        synchronized(this){ counter++; }
        int[] arr={1,2,3};int[][] grid=new int[2][3];
        var list=List.of(1,2,3).stream().filter(x->x>1).map(x->x*2).collect(Collectors.toList());
        Optional.ofNullable(block).map(String::trim).orElseGet(()->"none");
        Runnable r=()->{System.out.println(arr.length+grid.length+list.size());};
        r.run();
        assert counter>=0:"counter";
        return block+"x"+(counter>0?"a":"b");
    }

    // line comment
    /* block comment */
    abstract void run() throws IOException,InterruptedException;

    @Override public void close() throws IOException {}
    @Override public int compareTo(Sample<T> other){ return 0; }
    public static void main(String... args) throws Exception { new Object(){ int v=1; }.hashCode(); }
}
