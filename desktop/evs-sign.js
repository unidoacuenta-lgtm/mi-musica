// Firma VMP de castLabs (la "certificación" que pide Spotify para su reproductor dentro de la app).
// Se ejecuta al empaquetar, solo si GitHub tiene las credenciales EVS (secretos EVS_ACCOUNT y EVS_PASSWORD).
const { execSync } = require('child_process');
const fs = require('fs');
const path = require('path');

exports.default = async function (context) {
  if (!process.env.EVS_SIGN) { console.log('VMP: sin firma (no hay credenciales de castLabs EVS)'); return; }
  console.log('VMP: firmando', context.appOutDir);
  // Va en «afterSign»: electron-builder ya le puso ícono y versión al .exe; si firmáramos antes, eso rompería la firma
  execSync(`python -m castlabs_evs.vmp -n sign-pkg "${context.appOutDir}"`, { stdio: 'inherit' });
  execSync(`python -m castlabs_evs.vmp verify-pkg "${context.appOutDir}"`, { stdio: 'inherit' });
  // Marca para que la app sepa que está firmada
  fs.writeFileSync(path.join(context.appOutDir, 'resources', 'vmp-signed.txt'), new Date().toISOString());
};
