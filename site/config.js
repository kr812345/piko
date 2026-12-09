/* Piko site config — APK URL resolves from GitHub Pages host when possible. */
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

  window.PIKO = {
    owner: owner,
    repo: repo,
    apkUrl:
      "https://github.com/" +
      owner +
      "/" +
      repo +
      "/releases/latest/download/piko.apk",
  };
})();
