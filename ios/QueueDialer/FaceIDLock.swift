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
        let policy: LAPolicy
        // Prefer biometric if the device can do it; otherwise the passcode.
        // Only `.none` is named (it is the one case that has survived every
        // SDK rename); `default` covers whatever the device's biometric
        // type is (Face ID / Touch ID / Optic ID) without betting on the
        // exact new case names.
        switch context.biometryType {
        case .none:
            policy = .deviceOwnerAuthentication
        default:
            policy = .deviceOwnerAuthenticationWithBiometrics
        }
        return (try? await context.evaluatePolicy(policy, localizedReason: reason)) ?? false
    }

    /// Whether the user actually has a biometric enrolled.
    static var supportsBiometrics: Bool {
        switch LAContext().biometryType {
        case .none: return false
        default: return true
        }
    }
}
