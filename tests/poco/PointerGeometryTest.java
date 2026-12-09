package com.tungsten.fcl.control.view;
public class PointerGeometryTest {
    private static int checks;
    private static void ok(boolean value){checks++;if(!value)throw new AssertionError("Check "+checks);}
    private static void near(float actual,float expected){ok(Math.abs(actual-expected)<0.01f);}
    public static void main(String[] args){
        int[][] displays={{2400,1080},{2712,1220},{1600,720},{1920,1080},{1280,720},{1080,2400},{1100,520}};
        for(int[] d:displays)for(double scale:new double[]{.45,.5,.6,.75,1.0}){
            int w=d[0],h=d[1],bw=PointerGeometry.scaled(w,scale),bh=PointerGeometry.scaled(h,scale);
            for(int offset:new int[]{0,37,111}){
                near(PointerGeometry.project(offset+w*.25f,offset,w,bw),bw*.25f);
                near(PointerGeometry.project(offset+w*.75f,offset,w,bw),bw*.75f);
                near(PointerGeometry.project(offset+h*.5f,offset,h,bh),bh*.5f);
                near(PointerGeometry.project(offset-1,offset,w,bw),0);
                near(PointerGeometry.project(offset+w,offset,w,bw),bw-1);
                ok(PointerGeometry.contains(offset,offset,offset,offset,w,h));
                ok(!PointerGeometry.contains(offset+w,offset,offset,offset,w,h));
                ok(!PointerGeometry.contains(offset,offset+h,offset,offset,w,h));
            }
            int[] fit=PointerGeometry.fit(w,h,1920,1080);
            ok(fit[0]<=w&&fit[1]<=h);
            ok(Math.abs(fit[0]/(double)fit[1]-1920d/1080d)<.01);
            near(PointerGeometry.project((w-fit[0])/2f+fit[0]/2f,(w-fit[0])/2,fit[0],1920),960+((w-fit[0])%2)*960f/fit[0]);
        }
        ok(Float.isNaN(PointerGeometry.project(1,0,0,1)));
        ok(!PointerGeometry.contains(Float.NaN,0,0,0,10,10));
        ok(PointerGeometry.scaled(100,Double.NaN)==0);
        ok(PointerGeometry.scaled(2400.5,.6)==1440);
        ok(PointerGeometry.scaled(2400.75,1)==2401);
        ok(PointerGeometry.scaled(Double.NaN,.6)==0);
        ok(PointerGeometry.scaled(2712.25,.75)==2034);
        System.out.println(checks+" pointer geometry checks passed");
    }
}
