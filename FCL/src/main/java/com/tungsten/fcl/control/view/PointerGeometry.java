package com.tungsten.fcl.control.view;

/** Pixel coordinates shared by the game framebuffer and the visible Android texture. */
public final class PointerGeometry {
    private PointerGeometry() {}
    public static float clamp(float value,float low,float high) {
        return Math.max(low,Math.min(high,value));
    }
    public static boolean contains(float x,float y,int left,int top,int width,int height) {
        return Float.isFinite(x)&&Float.isFinite(y)&&width>0&&height>0
                &&x>=left&&y>=top&&x-left<width&&y-top<height;
    }
    public static float project(float position,int origin,int extent,int framebuffer) {
        if(!Float.isFinite(position)||extent<=0||framebuffer<=0)return Float.NaN;
        return clamp((float)((position-origin)*(double)framebuffer/extent),0,framebuffer-1f);
    }
    public static int[] fit(int w,int h,int targetW,int targetH) {
        if(w<=0||h<=0||targetW<=0||targetH<=0)return new int[]{0,0};
        double factor=Math.min(w/(double)targetW,h/(double)targetH);
        return new int[]{Math.max(1,Math.min(w,(int)Math.round(targetW*factor))),
                Math.max(1,Math.min(h,(int)Math.round(targetH*factor)))};
    }
    public static int scaled(double extent,double factor) {
        if(!Double.isFinite(extent)||extent<=0||!Double.isFinite(factor)||factor<=0)return 0;
        return Math.max(1,(int)Math.min(Integer.MAX_VALUE,Math.round(extent*factor)));
    }
}
