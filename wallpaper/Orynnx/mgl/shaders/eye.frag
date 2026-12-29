#version 300 es
precision highp float;
uniform vec4 uMotion;
uniform vec4 uPull;
uniform float uJoy;
in vec2 vUv;
out vec4 fragColor;
void main(){
 vec2 uv=vUv;
 float pinch=min(length(uPull.xy)*3.5,1.);
 float e=clamp(uJoy+.22*pinch,0.,1.);
 float lid=.08+.62*e;
 if(e>.02){
  float c=uv.x-.473;
  float arc=lid-.22*c*c;
  if(uv.y<arc-.085) discard;
  if(uv.y<arc){fragColor=vec4(.125,.145,.227,1.);return;}
  if(e>.85) discard;
 }
 vec3 L=vec3(.847,.843,.898),W=vec3(1.,.992,.988);
 vec3 G=vec3(1.,.831,.329),B=vec3(.463,.278,.129);
 vec3 O=vec3(.714,.471,.161),D=vec3(.455,.263,.114);
 vec3 H=vec3(1.,.996,.969);
 vec3 col=mix(L,W,step(.372,uv.y));
 vec2 p=uv-vec2(.473,.479)-vec2(-.068*uMotion.x,-.048*uMotion.y);
 vec3 body=mix(O,G,step(-.082,p.y));
 col=mix(col,B,1.-step(1.,length(p/vec2(.155,.294))));
 col=mix(col,body,1.-step(1.,length(p/vec2(.141,.266))));
 col=mix(col,D,1.-step(1.,length((p-vec2(.011,-.068))/vec2(.048,.147))));
 col=mix(col,H,1.-step(1.,length((p-vec2(.017,-.130))/vec2(.038,.051))));
 fragColor=vec4(col,1.);
}
