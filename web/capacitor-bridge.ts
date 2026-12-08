// Entry that gets esbuild-bundled into dist/capacitor.js and loaded with a
// plain <script src="capacitor.js"></script> tag. Without a framework, the
// Capacitor JS side must be explicitly attached to `window` so the app's
// inline scripts can use it.
//
// Importing @capacitor/haptics triggers its top-level registerPlugin(), which
// populates Capacitor.Plugins.Haptics. We re-expose both on window.
import { Capacitor, registerPlugin } from '@capacitor/core';
import { Haptics } from '@capacitor/haptics';

// Keep the re-export so a future consumer can import { Haptics } from the bridge.
export { Capacitor, Haptics, registerPlugin };

// Expose on the global scope for the inline <script> in index.html.
(globalThis as any).Capacitor = Capacitor;
(globalThis as any).Haptics = Haptics;
