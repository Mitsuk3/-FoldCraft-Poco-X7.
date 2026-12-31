package com.tungsten.fcl.ui.multiplayer;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.io.IOException;
import java.util.Arrays;
import java.util.Random;

public final class PocoBoundedInputTest {
    private static int checks;
    private static void check(boolean ok) { if (!ok) throw new AssertionError("case "+checks); checks++; }
    private static InputStream fragment(byte[] data, final int max, final boolean zero) {
        return new ByteArrayInputStream(data) {
            private int count;
            @Override public synchronized int read(byte[] b,int off,int len) {
                if(zero && ++count%3==0 && len>0)return 0;
                return super.read(b,off,Math.min(max,len));
            }
        };
    }
    public static void main(String[] args) throws Exception {
        byte[] data=new byte[1048577];new Random(39).nextBytes(data);
        for(int limit:new int[]{0,1,7,8192,262144,262145,524288,1048576}) {
            for(int length:new int[]{0,1,limit/2,limit,limit+1}) {
                byte[] src=Arrays.copyOf(data,length);
                for(int max:new int[]{1,17,8192,524288}) {
                    for(boolean zero:new boolean[]{false,true}) {
                        InputStream in=fragment(src,max,zero);
                        byte[] result=PocoBoundedInput.readAtMost(in,limit);
                        check(Arrays.equals(result,Arrays.copyOf(src,Math.min(limit,length))));
                        check(in.read()==(length>limit?(src[limit]&255):-1));
                    }
                }
            }
        }
        for(int invalid:new int[]{-1,1048577,Integer.MAX_VALUE}) {
            try { PocoBoundedInput.readAtMost(new ByteArrayInputStream(data),invalid);throw new AssertionError("accepted invalid limit"); }
            catch(IllegalArgumentException expected){check(true);}
        }
        try {
            PocoBoundedInput.readAtMost(new InputStream(){
                @Override public int read() throws IOException {throw new IOException("expected");}
            },1);
            throw new AssertionError("lost IO error");
        }catch(IOException expected){check("expected".equals(expected.getMessage()));}
        System.out.println("PocoBoundedInput: "+checks+" checks passed");
    }
}
