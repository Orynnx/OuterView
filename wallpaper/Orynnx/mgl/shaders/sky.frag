#version 300 es
precision highp float;
uniform vec4 uBg;
in vec2 vPos;
out vec4 fragColor;
float e(float v){
 return 1./(1.+exp(-2.*clamp(v,-10.,10.)));
}
void main(){
 float x=vPos.x-uBg.x;
 float y=vPos.y-uBg.y;
 float u=(x-584.)/302.;
 float a=y-148.+.315*(x-590.)-48.*sin(u*3.8+.05);
 vec3 g=vec3(52.,64.,97.);
 g=mix(g,vec3(90.,112.,154.),e((x-524.)/222.)*.79);
 g=mix(g,vec3(35.,45.,73.),e((a+65.)/70.));
 g=mix(g,vec3(80.,94.,121.),e((a+5.)/48.)*.43);
 g=mix(g,vec3(152.,172.,211.),e(a/2.75));
 g=mix(g,vec3(60.,80.,119.),e((a-18.)/26.));
 g=mix(g,vec3(71.,89.,128.),e((a-87.)/39.));
 g=mix(g,vec3(133.,150.,185.),e((y-452.)/117.)*.65);
 vec3 c=g/255.;
 if(uBg.z>.5){
  vec3 t=uBg.z<1.5?vec3(1.06,.86,1.16):uBg.z<2.5?vec3(1.26,.88,.96):vec3(.72,1.08,1.06);
  c=clamp(c*t,0.,1.);
 }
 fragColor=vec4(c,1.);
}
