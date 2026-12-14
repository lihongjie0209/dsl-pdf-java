// Run with fontkit3.0.0 available: node scripts/reference-fontkit.mjs /absolute/fontkit/dist/node/index.js /repo/fixtures/fonts/Roboto-Regular.ttf
import {pathToFileURL} from 'node:url';
import {readFileSync} from 'node:fs';
import {createHash} from 'node:crypto';
const [modulePath,fontPath]=process.argv.slice(2);
if(!modulePath||!fontPath)throw new Error('Expected fontkit module entry path and Roboto fixture path');
const fontkit=await import(pathToFileURL(modulePath));
const font=fontkit.openSync(fontPath);
console.log(JSON.stringify({reference:'fontkit3.0.0',fixture:'fixtures/fonts/Roboto-Regular.ttf',sha256:createHash('sha256').update(readFileSync(fontPath)).digest('hex'),familyName:font.familyName,postscriptName:font.postscriptName,unitsPerEm:font.unitsPerEm,numGlyphs:font.numGlyphs,ascent:font.ascent,descent:font.descent,lineGap:font.lineGap,bbox:font.bbox,glyphs:[32,65,66,233,64259,1114111].map(cp=>({cp,id:font.glyphForCodePoint(cp).id,advance:font.glyphForCodePoint(cp).advanceWidth})),shapedFfi:font.layout('ffi').glyphs.map(g=>({id:g.id,width:g.advanceWidth,codePoints:g.codePoints}))},null,2));
