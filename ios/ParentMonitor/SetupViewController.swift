import UIKit

class SetupViewController: UIViewController {

    private let serverField = UITextField()
    private let apiKeyField = UITextField()
    private let statusLabel = UILabel()

    override func viewDidLoad() {
        super.viewDidLoad()
        title = "Family Safety Monitor"
        view.backgroundColor = .systemBackground
        setupUI()
        loadSettings()
    }

    private func setupUI() {
        let stack = UIStackView()
        stack.axis = .vertical
        stack.spacing = 16
        stack.translatesAutoresizingMaskIntoConstraints = false
        view.addSubview(stack)

        NSLayoutConstraint.activate([
            stack.leadingAnchor.constraint(equalTo: view.leadingAnchor, constant: 24),
            stack.trailingAnchor.constraint(equalTo: view.trailingAnchor, constant: -24),
            stack.centerYAnchor.constraint(equalTo: view.centerYAnchor)
        ])

        let titleLabel = UILabel()
        titleLabel.text = "Family Safety Setup"
        titleLabel.font = .boldSystemFont(ofSize: 28)
        stack.addArrangedSubview(titleLabel)

        // Note about iOS limitations
        let noteLabel = UILabel()
        noteLabel.text = """
        iOS Limitations:
        - Cannot read SMS or call logs directly
        - Can detect incoming calls via CallKit
        - Can capture push notifications via Notification Service Extension
        - Use Screen Time API for app usage data
        """
        noteLabel.font = .systemFont(ofSize: 13)
        noteLabel.textColor = .secondaryLabel
        noteLabel.numberOfLines = 0
        stack.addArrangedSubview(noteLabel)

        configureTextField(serverField, placeholder: "Server URL (https://your-server.com)")
        stack.addArrangedSubview(serverField)

        configureTextField(apiKeyField, placeholder: "Device API Key")
        stack.addArrangedSubview(apiKeyField)

        let saveBtn = UIButton(type: .system)
        saveBtn.setTitle("Save & Start Monitoring", for: .normal)
        saveBtn.titleLabel?.font = .boldSystemFont(ofSize: 16)
        saveBtn.backgroundColor = .systemBlue
        saveBtn.setTitleColor(.white, for: .normal)
        saveBtn.layer.cornerRadius = 10
        saveBtn.heightAnchor.constraint(equalToConstant: 50).isActive = true
        saveBtn.addTarget(self, action: #selector(saveAndStart), for: .touchUpInside)
        stack.addArrangedSubview(saveBtn)

        statusLabel.font = .systemFont(ofSize: 14)
        statusLabel.textColor = .secondaryLabel
        statusLabel.numberOfLines = 0
        stack.addArrangedSubview(statusLabel)
    }

    private func configureTextField(_ field: UITextField, placeholder: String) {
        field.placeholder = placeholder
        field.borderStyle = .roundedRect
        field.autocapitalizationType = .none
        field.autocorrectionType = .no
    }

    private func loadSettings() {
        let defaults = UserDefaults.standard
        serverField.text = defaults.string(forKey: "server_url")
        apiKeyField.text = defaults.string(forKey: "api_key")
        updateStatus()
    }

    @objc private func saveAndStart() {
        guard let server = serverField.text, !server.isEmpty,
              let apiKey = apiKeyField.text, !apiKey.isEmpty else {
            showAlert("Please enter server URL and API key")
            return
        }

        let defaults = UserDefaults.standard
        defaults.set(server.trimmingCharacters(in: CharacterSet(charactersIn: "/")), forKey: "server_url")
        defaults.set(apiKey.trimmingCharacters(in: .whitespaces), forKey: "api_key")
        defaults.set(true, forKey: "monitoring_active")

        SyncManager.shared.startMonitoring()
        updateStatus()
        showAlert("Monitoring started")
    }

    private func updateStatus() {
        let active = UserDefaults.standard.bool(forKey: "monitoring_active")
        statusLabel.text = "Status: \(active ? "ACTIVE" : "STOPPED")"
    }

    private func showAlert(_ message: String) {
        let alert = UIAlertController(title: nil, message: message, preferredStyle: .alert)
        alert.addAction(UIAlertAction(title: "OK", style: .default))
        present(alert, animated: true)
    }
}
