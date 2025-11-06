/*
 * Copyright 2017 Google LLC
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *   http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

precision mediump float;

uniform sampler2D u_Texture;
uniform vec4 u_LightingParameters;
uniform vec4 u_MaterialParameters;
uniform vec4 u_ColorCorrectionParameters;
varying vec3 v_ViewPosition;
varying vec3 v_ViewNormal;
varying vec2 v_TexCoord;
uniform vec4 u_ObjColor;

void main() {
    vec3 viewNormal = normalize(v_ViewNormal);
    float lighting = max(dot(viewNormal, normalize(u_LightingParameters.xyz)), 0.0);
    float ambient = u_MaterialParameters.x;
    float diffuse = u_MaterialParameters.y * lighting;
    float specular = u_MaterialParameters.z * pow(max(dot(reflect(-normalize(u_LightingParameters.xyz), viewNormal), normalize(-v_ViewPosition)), 0.0), u_MaterialParameters.w);

    vec4 baseColor = texture2D(u_Texture, v_TexCoord);
    vec4 color = (ambient + diffuse) * baseColor * u_ObjColor;
    color.rgb += specular;
    color *= u_ColorCorrectionParameters;
    gl_FragColor = color;
}
