package com.tungsten.fcllibrary.util;
public final class DpiGeometryTest {
    private static int n;
    private static void check(boolean b) { if (!b) throw new AssertionError("case " + n); n++; }
    public static void main(String[] args) {
        check(DpiGeometry.validCustom(0)); check(DpiGeometry.validCustom(120)); check(DpiGeometry.validCustom(960));
        check(!DpiGeometry.validCustom(119)); check(!DpiGeometry.validCustom(961)); check(!DpiGeometry.validCustom(-1));
        for (int dpi : new int[]{160, 320, 393, 480, 600, 720}) {
            check(DpiGeometry.effective(dpi,100,0)==dpi);
            check(DpiGeometry.effective(dpi,125,0)==Math.round(dpi*1.25f));
            check(DpiGeometry.effective(dpi,150,420)==420);
        }
        for(int width : new int[]{375,720,1080,1220,2400,2712}) {
            check(DpiGeometry.size(width*2,width)==width);
            check(DpiGeometry.position(width,width,1000)==0);
            check(DpiGeometry.permille(50,width,width)==0);
            int size=width/5; int x=DpiGeometry.position(width,size,750);
            check(x>=0 && x+size<=width);
            check(Math.abs(DpiGeometry.permille(x,width,size)-750)<=2);
        }
        System.out.println("DpiGeometry: "+n+" checks");
    }
}
