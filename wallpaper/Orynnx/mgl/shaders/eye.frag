#version 300 es
precision highp float;
precision highp int;
in vec2 vUv;
out vec4 fragColor;
ATLAS
vec3 pixel(ivec2 p){
 int x=p.x-40;
 int y=p.y-22;
 if(x<0||x>=40||y<0||y>=80)return colors[p.y<48?0:1];
 return colors[(rows[y*4+x/10]>>uint(3*(x%10)))&7u];
}
void main(){
 vec2 t=vUv*128.-.5;
 ivec2 p=ivec2(floor(t));
 vec2 f=fract(t);
 vec3 a=mix(pixel(p),pixel(p+ivec2(1,0)),f.x);
 vec3 b=mix(pixel(p+ivec2(0,1)),pixel(p+ivec2(1)),f.x);
 fragColor=vec4(mix(a,b,f.y)/255.,1.);
}
