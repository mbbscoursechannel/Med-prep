MED PREP — NEET PG + INI-CET

Included:
- index.html: working mobile-friendly study app
- manifest.webmanifest and sw.js: PWA install/offline shell support

Important storage design:
Your 200 GB videos are NOT copied into the app. The app stores a subject/topic index only.
To play a video or open a PDF, tap Open file and select that file from your phone. Android browser security may require selecting it again on a later visit.
The app stores its question bank, resource index and test history in the browser's local storage. Use Backup regularly.
The app does not yet extract MCQs automatically from PDF files. You can add questions manually or import a CSV question bank.

To install as a home-screen app:
1. Host these files on a free HTTPS static host (for example GitHub Pages).
2. Open the published website in Chrome on Android.
3. Chrome menu (three dots) > Add to Home screen / Install app.
A direct local HTML file can be opened in a browser for a basic trial, but PWA installation and offline caching require HTTPS hosting.
