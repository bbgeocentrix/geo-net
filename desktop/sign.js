const { execFileSync } = require('child_process')
// Ad-hoc signs the Mac app; Apple Silicon will not run a broken signature.
exports.default = async c => {
  if (c.electronPlatformName !== 'darwin') return
  execFileSync('codesign', ['--force', '--deep', '--sign', '-', `${c.appOutDir}/${c.packager.appInfo.productFilename}.app`], { stdio: 'inherit' })
}
