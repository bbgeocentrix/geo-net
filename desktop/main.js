const { app, BrowserWindow } = require('electron')
const open = () => new BrowserWindow({ width: 1200, height: 800, backgroundColor: '#0a1020', autoHideMenuBar: true, webPreferences: { webviewTag: true } }).loadFile('index.html')
app.on('web-contents-created', (_, c) => {
  if (c.getType() !== 'webview') return
  // Pop-ups from web pages open as tabs.
  c.setWindowOpenHandler(({ url }) => {
    if (/^https?:/.test(url)) c.hostWebContents.executeJavaScript(`newTab(${JSON.stringify(url)})`)
    return { action: 'deny' }
  })
})
app.whenReady().then(open)
app.on('activate', () => { if (!BrowserWindow.getAllWindows().length) open() })
app.on('window-all-closed', () => { if (process.platform !== 'darwin') app.quit() })
