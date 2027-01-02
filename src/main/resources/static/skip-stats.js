/* Open any page with ?stats=off to leave this browser out of Cloudflare Web Analytics, and ?stats=on to count it again. The cookie covers every vikasdubey.com subdomain. */
(function () {
  var ask = new URLSearchParams(location.search).get('stats');
  var off = ask === 'off' || (ask !== 'on' && /(^|; )stats=off(;|$)/.test(document.cookie));
  if (off || ask === 'on') { /* written again on every visit, so it does not run out */
    document.cookie = 'stats=off; path=/; SameSite=Lax; max-age=' + (off ? 34560000 : 0) +
      (/(^|\.)vikasdubey\.com$/.test(location.hostname) ? '; domain=vikasdubey.com; Secure' : '');
  }
  if (off) window.__cfBeacon = { load: 'single' }; /* Cloudflare's script sees this, thinks it already ran, and stops */
  if (ask === 'off' || ask === 'on') addEventListener('DOMContentLoaded', function () {
    var saved = /(^|; )stats=off(;|$)/.test(document.cookie), note = document.createElement('p');
    note.setAttribute('role', 'status');
    note.style.cssText = 'position:fixed;left:1rem;bottom:1rem;z-index:9999;margin:0;padding:.6rem 1rem;border-radius:6px;background:#111;color:#fff;font:14px/1.4 system-ui,sans-serif';
    note.textContent = saved ? 'Visits from this browser are not counted.' : off ? 'This browser blocks cookies, so only this page is not counted.' : 'Visits from this browser are counted.';
    document.body.append(note);
  });
})();
