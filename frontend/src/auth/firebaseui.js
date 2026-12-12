/* Dynamic-import boundary for FirebaseUI + its CSS.
   Loads firebaseui and its default CSS only on demand, so the dashboard
   entry no longer bundles the widget. FirebaseUI is absent from the dashboard
   entry until this boundary is crossed (sign-in screen). */

let firebaseuiModule = null;
let cssLoaded = false;

function loadFirebaseUICSS() {
  if (cssLoaded || typeof document === 'undefined') return Promise.resolve();
  cssLoaded = true;
  return new Promise((resolve, reject) => {
    const link = document.createElement('link');
    link.rel = 'stylesheet';
    link.href =
      'https://cdn.firebase.com/libs/firebaseui/6.1.0/firebaseui.css';
    link.onload = resolve;
    link.onerror = reject;
    document.head.appendChild(link);
  });
}

/** Lazily imports firebaseui and injects its CSS. Resolves to the firebaseui
   namespace object. Rejects if firebaseui is unavailable or CSS fails. */
export async function loadFirebaseUI() {
  if (!firebaseuiModule) {
    await loadFirebaseUICSS();
    // eslint-disable-next-line no-restricted-imports
    firebaseuiModule = await import('firebaseui');
  }
  return firebaseuiModule;
}

export { loadFirebaseUI as firebaseui };
