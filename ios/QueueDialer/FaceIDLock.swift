import LocalAuthentication

/// Face ID / Touch ID / device-passcode gate for resuming a saved session —
/// the iOS equivalent of Android's `BiometricPrompt`. On a cold start the
/// app resumes the queue but the *outcome / cursor* state stays locked until
/// the user authenticates, matching the Android "biometricLocked" flag.
enum FaceIDLock {
    /// Prompt for biometric (falling back to device passcode). Returns true
    /// on a successful match, false on failure or cancel.
    static func authenticate(reason: String = "Unlock your dialing session") async -> Bool {
        let context = LAContext()
        var error: NSError?
        let policy: LAPolicy
        // Prefer biometric if the device can do it; otherwise the passcode.
        switch context.biometryType {
        case .biometryFaceID, .biometryTouchID:
            policy = .deviceOwnerAuthenticationWithBiometrics
        case .none:
            policy = .deviceOwnerAuthentication
        }
        return (try? await context.evaluatePolicy(policy, localizedReason: reason)) ?? false
    }

    /// Whether the user actually has a biometric enrolled.
    static var supportsBiometrics: Bool {
        switch LAContext().biometryType {
        case .biometryFaceID, .biometryTouchID: return true
        default: return false
        }
    }
}
