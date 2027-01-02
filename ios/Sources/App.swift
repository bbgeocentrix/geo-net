import SwiftUI
import WebKit

final class Browser: NSObject, ObservableObject, WKNavigationDelegate, WKUIDelegate {
  let web = WKWebView()
  @Published var address = ""
  @Published var marks = UserDefaults.standard.stringArray(forKey: "marks") ?? []

  override init() {
    super.init()
    web.navigationDelegate = self
    web.uiDelegate = self
    web.allowsBackForwardNavigationGestures = true
    open("https://duckduckgo.com")
  }

  func open(_ text: String) {
    let q = text.trimmingCharacters(in: .whitespaces)
    if q.isEmpty { return }
    var url: URL?
    if q.hasPrefix("http://") || q.hasPrefix("https://") { url = URL(string: q) }
    else if q.contains(".") && !q.contains(" ") { url = URL(string: "https://" + q) }
    if url == nil {
      var c = URLComponents(string: "https://duckduckgo.com/")!
      c.queryItems = [URLQueryItem(name: "q", value: q)]
      url = c.url
    }
    web.load(URLRequest(url: url!))
  }

  func bookmark() {
    guard let u = web.url?.absoluteString, !marks.contains(u) else { return }
    marks.insert(u, at: 0)
    UserDefaults.standard.set(marks, forKey: "marks")
  }

  func webView(_ w: WKWebView, didCommit n: WKNavigation!) { address = w.url?.absoluteString ?? "" }

  // Links that ask for a new window open in this view.
  func webView(_ w: WKWebView, createWebViewWith c: WKWebViewConfiguration,
               for a: WKNavigationAction, windowFeatures: WKWindowFeatures) -> WKWebView? {
    w.load(a.request)
    return nil
  }
}

struct WebView: UIViewRepresentable {
  let web: WKWebView
  func makeUIView(context: Context) -> WKWebView { web }
  func updateUIView(_ v: WKWebView, context: Context) {}
}

struct ContentView: View {
  @StateObject private var b = Browser()
  var body: some View {
    VStack(spacing: 6) {
      TextField("Search or URL", text: $b.address)
        .textFieldStyle(.roundedBorder)
        .keyboardType(.webSearch)
        .textInputAutocapitalization(.never)
        .autocorrectionDisabled()
        .onSubmit { b.open(b.address) }
        .padding(.horizontal)
      WebView(web: b.web)
      HStack {
        Button { b.web.goBack() } label: { Image(systemName: "chevron.left") }
        Spacer()
        Button { b.web.goForward() } label: { Image(systemName: "chevron.right") }
        Spacer()
        Button { b.web.reload() } label: { Image(systemName: "arrow.clockwise") }
        Spacer()
        Button { b.bookmark() } label: { Image(systemName: "star") }
        Spacer()
        Menu {
          ForEach(b.marks, id: \.self) { m in Button(m) { b.open(m) } }
        } label: { Image(systemName: "book") }
      }
      .padding(.horizontal, 24).padding(.bottom, 6)
    }
  }
}

@main struct GeoNetApp: App {
  var body: some Scene { WindowGroup { ContentView() } }
}
