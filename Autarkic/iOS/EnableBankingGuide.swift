#if os(iOS)
import SwiftUI
import UniformTypeIdentifiers

/// Walks someone through creating their own Enable Banking application, then takes its ID and key.
/// In Enable Banking's "restricted mode", for personal, non-commercial use, the app can only read
/// accounts you link to it yourself. Autarkic calls it straight from the phone; nothing goes through a server.
struct EnableBankingGuide: View {
    @EnvironmentObject var model: AppModel
    @Environment(\.dismiss) private var dismiss
    @Environment(\.openURL) private var openURL
    @State private var appId = ""
    @State private var keyURL: URL?
    @State private var picking = false
    @State private var busy = false
    @State private var copied = false
    @State private var error: String?
    /// Called once the ID and key work. Defaults to closing the screen.
    var onDone: (() -> Void)?

    static let signIn = URL(string: "https://enablebanking.com/sign-in/")!
    static let applications = URL(string: "https://enablebanking.com/cp/applications")!

    var body: some View {
        AppForm {
            Section {
                VStack(alignment: .leading, spacing: 8) {
                    Label("Link your own bank", systemImage: "building.columns.fill")
                        .font(.title3.weight(.semibold)).foregroundStyle(Theme.accent)
                    Text("Autarkic reads your accounts through Enable Banking, a licensed open‑banking provider used across Europe. You create your own Enable Banking app once, and Autarkic uses it straight from this iPhone, with no Autarkic server in between.")
                        .font(.footnote).foregroundStyle(.secondary)
                }
                .padding(.vertical, 4)
            }

            step(1, "Create an Enable Banking account") {
                Text("Sign in with your email. A new account is created automatically; open the link Enable Banking emails you.")
                Button { openURL(Self.signIn) } label: { Label("Open enablebanking.com", systemImage: "safari") }
            }

            step(2, "Register a new application") {
                Text("In the Control Panel open **API applications** and fill in **Add a new application**:")
                bullet("Environment: **Production** (to use your real bank). Sandbox only has test banks.")
                bullet("Private key: keep the default, **generate in the browser**.")
                bullet("Application name: anything, e.g. “My Autarkic”. Your bank shows it when you log in.")
                bullet("Allowed redirect URLs: paste exactly this:")
                HStack {
                    Text(EB.redirect).font(.caption.monospaced()).textSelection(.enabled).fixedSize(horizontal: false, vertical: true)
                    Spacer(minLength: 8)
                    Button {
                        UIPasteboard.general.string = EB.redirect
                        withAnimation { copied = true }
                    } label: { Image(systemName: copied ? "checkmark" : "doc.on.doc") }
                        .buttonStyle(.borderless)
                        .accessibilityLabel("Copy redirect URL")
                }
                .padding(10)
                .background(Theme.accent.opacity(0.08), in: RoundedRectangle(cornerRadius: 10))
                bullet("Fill any other required fields (email, description) and tap **Register**.")
                Button { openURL(Self.applications) } label: { Label("Open API applications", systemImage: "safari") }
            }

            step(3, "Keep the key file") {
                Text("Registering downloads a file like **1a2b3c4d-….pem**. That's your private key, and its name is your **application ID**. On iPhone it lands in Files → Downloads; on a computer, AirDrop it to this iPhone and save it to Files.")
            }

            step(4, "Activate it for your own accounts") {
                Text("A new Production app is **Inactive**. On the API applications page tap **Activate by linking accounts**, log in at your bank and accept the terms. The app becomes Active in restricted mode: it can only read the accounts you just linked, which is all Autarkic needs.")
            }

            Section {
                Button(keyURL == nil ? "Choose the .pem key file" : "Key: \(keyURL!.lastPathComponent)") { picking = true }
                TextField("Application ID", text: $appId)
                    .textInputAutocapitalization(.never).autocorrectionDisabled()
                    .font(.body.monospaced())
            } header: { stepHeader(5, "Give Autarkic your app") } footer: {
                Text("The ID fills in from the file name. Autarkic keeps the key in this iPhone's Keychain only; delete the file from Files afterwards.")
            }

            if let error { Section { Text(error).font(.footnote).foregroundStyle(Theme.bad) } }

            Section {
                Button {
                    Task { await save() }
                } label: {
                    HStack { Spacer(); if busy { ProgressView() } else { Text("Check and save").bold() }; Spacer() }
                }
                .disabled(busy || keyURL == nil || appId.trimmingCharacters(in: .whitespaces).isEmpty)
            } footer: {
                Text("Next you pick your bank and log in there, inside Autarkic. Banks give access for a limited time (often 90–180 days); Settings shows when it's time to reconnect.")
            }
        }
        .navigationTitle("Bank access")
        .keyboardDone()
        .navigationBarTitleDisplayMode(.inline)
        .fileImporter(isPresented: $picking, allowedContentTypes: [UTType(filenameExtension: "pem") ?? .data, .data, .plainText, .item]) { r in
            guard case .success(let url) = r else { return }
            keyURL = url
            error = nil
            let name = url.deletingPathExtension().lastPathComponent
            if UUID(uuidString: name) != nil { appId = name }
        }
    }

    private func save() async {
        guard let keyURL else { return }
        busy = true; defer { busy = false }
        error = nil
        if await model.setBankAccess(appId: appId, keyFile: keyURL) {
            if let onDone { onDone() } else { dismiss() }
        } else {
            error = (model.message ?? "That didn't work.") + " Check that the app is Active and the ID matches the key file."
        }
    }

    @ViewBuilder private func step<C: View>(_ n: Int, _ title: String, @ViewBuilder _ content: () -> C) -> some View {
        Section {
            VStack(alignment: .leading, spacing: 10) { content() }
                .font(.subheadline)
                .padding(.vertical, 4)
        } header: { stepHeader(n, title) }
    }

    private func stepHeader(_ n: Int, _ title: String) -> some View {
        HStack(spacing: 8) {
            Text("\(n)").font(.caption.weight(.bold)).foregroundStyle(Theme.onAccent)
                .frame(width: 20, height: 20).background(Theme.accent, in: Circle())
            Text(title).textCase(nil).font(.subheadline.weight(.semibold)).foregroundStyle(.primary)
        }
    }

    private func bullet(_ s: LocalizedStringKey) -> some View {
        HStack(alignment: .firstTextBaseline, spacing: 8) {
            Text("•").foregroundStyle(.secondary)
            Text(s)
        }
    }
}
#endif
