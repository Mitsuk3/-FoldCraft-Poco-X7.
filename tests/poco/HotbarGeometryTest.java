package com.tungsten.fcl.control.view;
public final class HotbarGeometryTest {
    public static void main(String[] args) {
        int checks=0;
        for (int width : new int[]{800, 1220, 1920, 2712}) {
            for (double factor : new double[]{.45,.5,.55,.65,.7,1.0}) {
                int fb=(int)(width*factor);
                for (int scale=1;scale<=4;scale++) {
                    int w=HotbarGeometry.project(180,scale,fb,width);
                    int h=HotbarGeometry.project(22,scale,fb,width);
                    for (int slot=1;slot<=9;slot++) {
                        if (HotbarGeometry.slot((slot-.5f)*w/9,h/2f,w,h)!=slot)
                            throw new AssertionError("Wrong slot "+slot);
                        checks++;
                    }
                    if (HotbarGeometry.slot(-1,0,w,h)!=0 ||
                        HotbarGeometry.slot(w,0,w,h)!=0 ||
                        HotbarGeometry.slot(0,h,w,h)!=0) throw new AssertionError("Outside");
                    checks+=3;
                }
            }
        }
        if (HotbarGeometry.slot(Float.NaN,0,100,20)!=0 ||
            HotbarGeometry.slot(0,0,0,20)!=0) throw new AssertionError("Invalid input");
        System.out.println("Hotbar geometry passed "+(checks+2)+" checks");
    }
}
