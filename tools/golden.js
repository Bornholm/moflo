// Références pour GeneratorTest : fiche, et empreinte du maillage nu.
const M = require('../prototype/mochi.js');
for (let i = 0; i < 300; i++) {
  const f = M.fiche('moflo' + i), v = M.maillage(f);
  let s = 0; for (const x of v) s += Math.abs(x);
  console.log(JSON.stringify({ fiche: f, sommets: v.length / M.PAS, somme: +s.toFixed(1) }));
}
