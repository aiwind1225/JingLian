package com.nua.campusauth.probe

import android.webkit.JavascriptInterface
import org.json.JSONObject

/**
 * 注入 WebView 的轻量抓包与输入监听 JS 桥接层。
 * - Hook window.fetch / XMLHttpRequest / HTMLFormElement.submit
 * - 实时采集 `<input type="password">` 与账号输入值到内存脱敏器
 * - 扫描可见的验证码 / 短信码 / 扫码登录交互特征
 */
class ProbeJsBridge(
    private val sanitizer: ProbeSanitizer,
    private val onCaptured: (CapturedRequestRecord) -> Unit,
    private val onHintsUpdated: (PageInteractiveHints) -> Unit,
) {

    @JavascriptInterface
    fun onPasswordInput(inputKey: String, value: String) {
        sanitizer.recordPasswordInput(inputKey, value)
    }

    @JavascriptInterface
    fun onAccountInput(inputKey: String, value: String) {
        sanitizer.recordAccountInput(inputKey, value)
    }

    @JavascriptInterface
    fun onNetworkCall(
        method: String,
        url: String,
        headersJson: String,
        body: String,
        responseSnippet: String,
        source: String,
    ) {
        if (url.isBlank()) return
        val headers = parseJsonMap(headersJson)
        onCaptured(
            CapturedRequestRecord(
                timestampMs = System.currentTimeMillis(),
                method = method.ifBlank { "GET" }.uppercase(),
                url = url.trim(),
                headers = headers,
                body = body,
                responseSnippet = responseSnippet.take(2000),
                source = source.ifBlank { "JS" },
            ),
        )
    }

    @JavascriptInterface
    fun onInteractiveHints(jsonText: String) {
        try {
            val obj = JSONObject(jsonText)
            onHintsUpdated(
                PageInteractiveHints(
                    hasCaptcha = obj.optBoolean("hasCaptcha", false),
                    hasSmsCode = obj.optBoolean("hasSmsCode", false),
                    hasQrLogin = obj.optBoolean("hasQrLogin", false),
                    reason = obj.optString("reason", ""),
                ),
            )
        } catch (_: Exception) {
            // 忽略异常提示解析错误
        }
    }

    private fun parseJsonMap(raw: String): Map<String, String> {
        if (raw.isBlank() || raw == "{}") return emptyMap()
        return try {
            val obj = JSONObject(raw)
            val map = linkedMapOf<String, String>()
            val keys = obj.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                map[k] = obj.optString(k, "")
            }
            map
        } catch (_: Exception) {
            emptyMap()
        }
    }

    companion object {
        const val BRIDGE_NAME = "JingLianProbe"

        /**
         * 注入页面的 JS 脚本（幂等执行，支持多次 onPageFinished / SPA 路由变化）。
         */
        val INJECT_SCRIPT: String = """
            (function() {
              try {
                var bridge = window.$BRIDGE_NAME;
                if (!bridge) return;

                function resolveUrl(raw) {
                  try { return new URL(raw, document.baseURI || location.href).href; }
                  catch (e) { return String(raw || ''); }
                }

                function bodyToString(b) {
                  if (b == null) return '';
                  if (typeof b === 'string') return b;
                  try {
                    if (typeof URLSearchParams !== 'undefined' && b instanceof URLSearchParams) {
                      return b.toString();
                    }
                    if (typeof FormData !== 'undefined' && b instanceof FormData) {
                      var parts = [];
                      b.forEach(function(v, k) {
                        parts.push(encodeURIComponent(k) + '=' + encodeURIComponent(typeof v === 'string' ? v : '[FILE]'));
                      });
                      return parts.join('&');
                    }
                    return String(b);
                  } catch (e) {
                    return '';
                  }
                }

                function inputKey(el, idx) {
                  return (el.id || '') + '|' + (el.name || '') + '|' + (el.type || '') + '|' + idx;
                }

                function syncInputs() {
                  try {
                    var inputs = document.querySelectorAll('input');
                    for (var i = 0; i < inputs.length; i++) {
                      var el = inputs[i];
                      var val = el.value || '';
                      var t = (el.type || 'text').toLowerCase();
                      var k = inputKey(el, i);
                      if (t === 'password') {
                        bridge.onPasswordInput(k, val);
                      } else if (t === 'text' || t === 'tel' || t === 'email' || t === 'number' || t === 'search') {
                        if (val.length >= 4) bridge.onAccountInput(k, val);
                      }
                    }
                  } catch (e) {}
                }

                function isVisible(el) {
                  if (!el) return false;
                  try {
                    var s = window.getComputedStyle(el);
                    if (!s || s.display === 'none' || s.visibility === 'hidden' || parseFloat(s.opacity) === 0) return false;
                    var r = el.getBoundingClientRect();
                    return r.width > 2 && r.height > 2;
                  } catch (e) { return false; }
                }

                function scanHints() {
                  try {
                    var hasCaptcha = false, hasSms = false, hasQr = false;
                    var reasons = [];
                    var inputs = document.querySelectorAll('input');
                    for (var i = 0; i < inputs.length; i++) {
                      var el = inputs[i];
                      if (!isVisible(el)) continue;
                      var meta = ((el.name || '') + ' ' + (el.id || '') + ' ' + (el.placeholder || '')).toLowerCase();
                      if (/短信|手机验证|smscode|sms_code|phonecode/.test(meta)) {
                        hasSms = true;
                        reasons.push('短信验证码输入框');
                      } else if (/验证码|图形码|captcha|vcode|checkcode|validcode|verifycode|randcode/.test(meta)) {
                        hasCaptcha = true;
                        reasons.push('图形验证码输入框');
                      }
                    }
                    var imgs = document.querySelectorAll('img');
                    for (var j = 0; j < imgs.length; j++) {
                      var im = imgs[j];
                      if (!isVisible(im)) continue;
                      var imMeta = ((im.src || '') + ' ' + (im.alt || '') + ' ' + (im.id || '') + ' ' + (im.className || '')).toLowerCase();
                      if (/captcha|vcode|checkcode|validcode|verifycode|randcode|getcode/.test(imMeta)) {
                        hasCaptcha = true;
                        reasons.push('验证码图片');
                      }
                      if (/qrcode|qr_code|wxlogin|wechat.*qr/.test(imMeta)) {
                        hasQr = true;
                        reasons.push('扫码图片');
                      }
                    }
                    var bodyText = (document.body && document.body.innerText ? document.body.innerText : '').slice(0, 2000);
                    if (/获取短信验证码|发送验证码|短信登录/.test(bodyText)) {
                      hasSms = true;
                      reasons.push('短信验证按钮');
                    }
                    if (/微信扫码登录|扫码认证|企业微信登录/.test(bodyText)) {
                      hasQr = true;
                      reasons.push('扫码登录提示');
                    }
                    bridge.onInteractiveHints(JSON.stringify({
                      hasCaptcha: hasCaptcha,
                      hasSmsCode: hasSms,
                      hasQrLogin: hasQr,
                      reason: reasons.slice(0, 3).join(' / ')
                    }));
                  } catch (e) {}
                }

                if (!window.__jinglianProbeHooked) {
                  window.__jinglianProbeHooked = true;

                  document.addEventListener('input', function(ev) {
                    var el = ev.target;
                    if (!el || el.tagName !== 'INPUT') return;
                    var t = (el.type || 'text').toLowerCase();
                    var k = (el.id || '') + '|' + (el.name || '') + '|' + t;
                    if (t === 'password') {
                      bridge.onPasswordInput(k, el.value || '');
                    } else if (t === 'text' || t === 'tel' || t === 'email' || t === 'number' || t === 'search') {
                      bridge.onAccountInput(k, el.value || '');
                    }
                  }, true);

                  document.addEventListener('change', function(ev) {
                    var el = ev.target;
                    if (!el || el.tagName !== 'INPUT') return;
                    var t = (el.type || 'text').toLowerCase();
                    var k = (el.id || '') + '|' + (el.name || '') + '|' + t;
                    if (t === 'password') bridge.onPasswordInput(k, el.value || '');
                  }, true);

                  // Hook fetch
                  if (typeof window.fetch === 'function') {
                    var origFetch = window.fetch;
                    window.fetch = function(input, init) {
                      var url = typeof input === 'string' ? input : (input && input.url ? input.url : '');
                      var method = (init && init.method) || (input && input.method) || 'GET';
                      var reqBody = init && init.body != null ? bodyToString(init.body) : '';
                      var headersObj = {};
                      try {
                        if (init && init.headers) {
                          if (typeof Headers !== 'undefined' && init.headers instanceof Headers) {
                            init.headers.forEach(function(v, k) { headersObj[k] = v; });
                          } else {
                            headersObj = init.headers;
                          }
                        }
                      } catch (e) {}
                      var fullUrl = resolveUrl(url);
                      return origFetch.apply(this, arguments).then(function(res) {
                        try {
                          res.clone().text().then(function(txt) {
                            bridge.onNetworkCall(String(method).toUpperCase(), fullUrl, JSON.stringify(headersObj), reqBody, (txt || '').slice(0, 2000), 'FETCH');
                          }).catch(function() {
                            bridge.onNetworkCall(String(method).toUpperCase(), fullUrl, JSON.stringify(headersObj), reqBody, '', 'FETCH');
                          });
                        } catch (e) {}
                        return res;
                      });
                    };
                  }

                  // Hook XMLHttpRequest
                  var origOpen = XMLHttpRequest.prototype.open;
                  var origSetHeader = XMLHttpRequest.prototype.setRequestHeader;
                  var origSend = XMLHttpRequest.prototype.send;
                  XMLHttpRequest.prototype.open = function(method, url) {
                    this.__jlMethod = String(method || 'GET').toUpperCase();
                    this.__jlUrl = resolveUrl(url);
                    this.__jlHeaders = {};
                    return origOpen.apply(this, arguments);
                  };
                  XMLHttpRequest.prototype.setRequestHeader = function(k, v) {
                    try {
                      if (!this.__jlHeaders) this.__jlHeaders = {};
                      this.__jlHeaders[k] = String(v);
                    } catch (e) {}
                    return origSetHeader.apply(this, arguments);
                  };
                  XMLHttpRequest.prototype.send = function(body) {
                    var xhr = this;
                    var reqBody = bodyToString(body);
                    xhr.addEventListener('loadend', function() {
                      try {
                        var resp = '';
                        if (!xhr.responseType || xhr.responseType === 'text') {
                          resp = String(xhr.responseText || '').slice(0, 2000);
                        }
                        bridge.onNetworkCall(xhr.__jlMethod || 'GET', xhr.__jlUrl || '', JSON.stringify(xhr.__jlHeaders || {}), reqBody, resp, 'XHR');
                      } catch (e) {}
                    });
                    return origSend.apply(this, arguments);
                  };

                  // Hook form submit (事件 + 原生 form.submit())
                  function captureForm(form) {
                    try {
                      syncInputs();
                      var action = resolveUrl(form.getAttribute('action') || location.href);
                      var method = String(form.getAttribute('method') || form.method || 'GET').toUpperCase();
                      var params = [];
                      var els = form.elements || [];
                      for (var i = 0; i < els.length; i++) {
                        var el = els[i];
                        if (!el.name) continue;
                        var t = (el.type || '').toLowerCase();
                        if ((t === 'checkbox' || t === 'radio') && !el.checked) continue;
                        params.push(encodeURIComponent(el.name) + '=' + encodeURIComponent(el.value || ''));
                      }
                      bridge.onNetworkCall(method, action, '{}', params.join('&'), '', 'FORM');
                    } catch (e) {}
                  }

                  document.addEventListener('submit', function(ev) {
                    if (ev.target && ev.target.tagName === 'FORM') {
                      captureForm(ev.target);
                    }
                  }, true);

                  var origSubmit = HTMLFormElement.prototype.submit;
                  HTMLFormElement.prototype.submit = function() {
                    captureForm(this);
                    return origSubmit.apply(this, arguments);
                  };
                }

                syncInputs();
                scanHints();
                setTimeout(scanHints, 800);
              } catch (e) {}
            })();
        """.trimIndent()
    }
}
