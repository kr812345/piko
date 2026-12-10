/* Piko site config — APK is same-origin; Releases stay the publish source. */
(function () {
  var DEFAULT_OWNER = "kr812345";
  var DEFAULT_REPO = "piko";

  var owner = DEFAULT_OWNER;
  var repo = DEFAULT_REPO;
  var host = typeof location !== "undefined" ? location.hostname : "";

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
    // Always same-origin. Android Chrome often fails GitHub's multi-hop
    // release redirect (github.com → signed release-assets blob) at 100%.
    apkUrl: "downloads/piko.apk",
    releaseUrl: releaseUrl,
  };
})();
