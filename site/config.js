/* Piko site config — APK URL resolves from GitHub Pages host when possible. */
(function () {
  var DEFAULT_OWNER = "kr812345";
  var DEFAULT_REPO = "piko";

  var owner = DEFAULT_OWNER;
  var repo = DEFAULT_REPO;
  var host = typeof location !== "undefined" ? location.hostname : "";
  var local =
    host === "localhost" ||
    host === "127.0.0.1" ||
    host === "0.0.0.0" ||
    host === "";

  var pages = host.match(/^([^.]+)\.github\.io$/i);
  if (pages) {
    owner = pages[1];
    var parts = (location.pathname || "/").split("/").filter(Boolean);
    if (parts.length) repo = parts[0];
  }

  var releaseUrl =
    "https://github.com/" +
    owner +
    "/" +
    repo +
    "/releases/latest/download/piko.apk";

  window.PIKO = {
    owner: owner,
    repo: repo,
    // Local serve keeps downloads/piko.apk; Pages / production use Releases.
    apkUrl: local ? "downloads/piko.apk" : releaseUrl,
    releaseUrl: releaseUrl,
  };
})();
