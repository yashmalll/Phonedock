// Download on the first Android visit. Keep the link available for retries and updates.
if (/Android/i.test(navigator.userAgent)) {
  try {
    if (!localStorage.getItem('apk-download-started')) {
      localStorage.setItem('apk-download-started', '1');
      window.location.assign('/PhoneDock.apk');
    }
  } catch {
    // Browsers with storage disabled can use the regular download link.
  }
}
