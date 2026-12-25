(function (root, factory) {
  'use strict';
  var api = factory();
  if (typeof module === 'object' && module.exports) module.exports = api;
  root.StardustThemeCore = api;
})(typeof globalThis !== 'undefined' ? globalThis : this, function () {
  'use strict';

  var MAX_THEME_BYTES = 131072;
  var MAX_PACK_BYTES = 32768;
  var MAX_DEPTH = 32;

  function StrictJsonError(code, message) {
    this.name = 'StrictJsonError';
    this.code = code;
    this.message = message;
    this.stack = new Error(message).stack;
  }
  StrictJsonError.prototype = Object.create(Error.prototype);
  StrictJsonError.prototype.constructor = StrictJsonError;

  function byteLength(text) {
    if (typeof TextEncoder !== 'undefined') return new TextEncoder().encode(text).length;
    return encodeURIComponent(text).replace(/%[0-9A-F]{2}/gi, 'x').length;
  }

  /**
   * Strict JSON lexer/parser: duplicate object keys, invalid escapes, raw
   * control characters, excessive nesting and trailing tokens are rejected
   * before any value reaches the draft state.
   */
  function parseStrictJson(text, options) {
    if (typeof text !== 'string') {
      throw new StrictJsonError('SCHEMA_INVALID', '请输入 JSON 文本');
    }
    var opts = options || {};
    var maxBytes = typeof opts.maxBytes === 'number' ? opts.maxBytes : MAX_THEME_BYTES;
    if (byteLength(text) > maxBytes) {
      throw new StrictJsonError('SCHEMA_INVALID', 'JSON 超过 ' + maxBytes + ' 字节上限');
    }
    var i = 0;

    function fail(message) {
      throw new StrictJsonError('SCHEMA_INVALID', message + '（位置 ' + i + '）');
    }
    function ws() {
      while (i < text.length) {
        var c = text.charCodeAt(i);
        if (c === 32 || c === 10 || c === 13 || c === 9) i++;
        else break;
      }
    }
    function parseString() {
      var start = i;
      i++;
      while (i < text.length) {
        var c = text.charCodeAt(i);
        if (c === 34) {
          i++;
          var raw = text.slice(start, i);
          try {
            return JSON.parse(raw);
          } catch (_e) {
            fail('字符串包含非法转义或代理对');
          }
        }
        if (c < 0x20) fail('字符串内出现未转义控制字符');
        if (c === 92) {
          i++;
          if (i >= text.length) fail('转义序列不完整');
          var e = text.charAt(i);
          if (e === 'u') {
            var hex = text.slice(i + 1, i + 5);
            if (!/^[0-9A-Fa-f]{4}$/.test(hex)) fail('\\u 转义需要 4 位十六进制');
            i += 5;
          } else if ('"\\/bfnrt'.indexOf(e) >= 0) {
            i++;
          } else {
            fail('不支持的转义字符');
          }
          continue;
        }
        i++;
      }
      fail('字符串未闭合');
    }
    function parseObject(depth, path) {
      if (depth > MAX_DEPTH) fail('JSON 嵌套超过 ' + MAX_DEPTH + ' 层');
      i++;
      var out = {};
      var seen = Object.create(null);
      ws();
      if (text.charAt(i) === '}') {
        i++;
        return out;
      }
      while (true) {
        ws();
        if (text.charAt(i) !== '"') fail('对象的键必须是双引号字符串');
        var key = parseString();
        if (seen[key]) fail('重复键 "' + key + '" @ ' + path);
        seen[key] = true;
        ws();
        if (text.charAt(i) !== ':') fail('对象键后缺少冒号');
        i++;
        var value = parseValue(depth + 1, path + '.' + key);
        Object.defineProperty(out, key, {
          value: value,
          enumerable: true,
          writable: true,
          configurable: true,
        });
        ws();
        var sep = text.charAt(i);
        if (sep === ',') {
          i++;
          continue;
        }
        if (sep === '}') {
          i++;
          return out;
        }
        fail('对象成员之间缺少逗号或右花括号');
      }
    }
    function parseArray(depth, path) {
      if (depth > MAX_DEPTH) fail('JSON 嵌套超过 ' + MAX_DEPTH + ' 层');
      i++;
      var out = [];
      ws();
      if (text.charAt(i) === ']') {
        i++;
        return out;
      }
      while (true) {
        out.push(parseValue(depth + 1, path + '[' + out.length + ']'));
        ws();
        var sep = text.charAt(i);
        if (sep === ',') {
          i++;
          continue;
        }
        if (sep === ']') {
          i++;
          return out;
        }
        fail('数组元素之间缺少逗号或右方括号');
      }
    }
    function parseValue(depth, path) {
      ws();
      if (i >= text.length) fail('JSON 数值/值不完整');
      var c = text.charAt(i);
      if (c === '{') return parseObject(depth, path);
      if (c === '[') return parseArray(depth, path);
      if (c === '"') return parseString();
      if (text.slice(i, i + 4) === 'true') {
        i += 4;
        return true;
      }
      if (text.slice(i, i + 5) === 'false') {
        i += 5;
        return false;
      }
      if (text.slice(i, i + 4) === 'null') {
        i += 4;
        return null;
      }
      var match = /^-?(?:0|[1-9][0-9]*)(?:\.[0-9]+)?(?:[eE][+-]?[0-9]+)?/.exec(text.slice(i));
      if (!match) fail('非法 JSON 值');
      var token = match[0];
      var num = Number(token);
      if (!isFinite(num)) fail('数值必须是有限数');
      i += token.length;
      return num;
    }

    ws();
    var result = parseValue(0, '$');
    ws();
    if (i !== text.length) fail('JSON 末尾存在多余内容');
    return result;
  }

  function clone(value) {
    return JSON.parse(JSON.stringify(value));
  }

  function deepEqual(a, b) {
    return JSON.stringify(a) === JSON.stringify(b);
  }

  function hasOwn(obj, key) {
    return Object.prototype.hasOwnProperty.call(obj, key);
  }

  function resolveRef(schema, node) {
    var current = node;
    var guard = 0;
    while (current && current.$ref) {
      if (++guard > 16) return null;
      var name = current.$ref.replace(/^#\/\$defs\//, '');
      current = schema.$defs && schema.$defs[name];
    }
    return current;
  }

  function matchesType(type, value) {
    if (type === 'object') return value !== null && typeof value === 'object' && !Array.isArray(value);
    if (type === 'array') return Array.isArray(value);
    if (type === 'integer') return typeof value === 'number' && Number.isInteger(value);
    if (type === 'number') return typeof value === 'number' && isFinite(value);
    if (type === 'string') return typeof value === 'string';
    if (type === 'boolean') return typeof value === 'boolean';
    return true;
  }

  var LOCKED_PATHS = [
    '$.schemaVersion',
    '$.palette.danger.stroke',
  ];
  var LOCKED_PREFIXES = ['$.nightVision'];

  function isLockedPath(path) {
    if (LOCKED_PATHS.indexOf(path) >= 0) return true;
    return LOCKED_PREFIXES.some(function (prefix) {
      return path === prefix || path.indexOf(prefix + '.') === 0 || path.indexOf(prefix + '[') === 0;
    });
  }

  function validateShape(schema, value, path, errors) {
    var node = resolveRef(schema, schema && schema.$defs && path === '$' ? schema : null);
    if (path === '$') node = schema;
    if (!node) return;
    if (node.const !== undefined && !deepEqual(value, node.const)) {
      errors.push({
        path: path,
        code: isLockedPath(path) ? 'LOCKED_VALUE' : 'SCHEMA_INVALID',
        message: path === '$.schemaVersion' ? '仅支持 schemaVersion=1' : '该值为锁定常量',
      });
      return;
    }
    if (node.enum && node.enum.every(function (v) { return !deepEqual(v, value); })) {
      errors.push({ path: path, code: 'SCHEMA_INVALID', message: '取值不在允许枚举内' });
      return;
    }
    if (node.type) {
      var types = Array.isArray(node.type) ? node.type : [node.type];
      if (!types.some(function (t) { return matchesType(t, value); })) {
        errors.push({ path: path, code: 'SCHEMA_INVALID', message: '类型应为 ' + types.join(' / ') });
        return;
      }
    }
    if (typeof value === 'string') {
      if (typeof node.minLength === 'number' && value.length < node.minLength) {
        errors.push({ path: path, code: 'SCHEMA_INVALID', message: '文本过短' });
      }
      if (typeof node.maxLength === 'number' && value.length > node.maxLength) {
        errors.push({ path: path, code: 'SCHEMA_INVALID', message: '文本超过 ' + node.maxLength + ' 字符' });
      }
      if (node.pattern) {
        var re = new RegExp(node.pattern);
        if (!re.test(value)) {
          errors.push({ path: path, code: isLockedPath(path) ? 'LOCKED_VALUE' : 'SCHEMA_INVALID', message: '格式不符合 Schema' });
        }
      }
    }
    if (typeof value === 'number') {
      if (typeof node.minimum === 'number' && value < node.minimum) {
        errors.push({ path: path, code: 'SCHEMA_INVALID', message: '低于最小值 ' + node.minimum });
      }
      if (typeof node.maximum === 'number' && value > node.maximum) {
        errors.push({ path: path, code: 'SCHEMA_INVALID', message: '超过最大值 ' + node.maximum });
      }
    }
    if (Array.isArray(value)) {
      if (typeof node.minItems === 'number' && value.length < node.minItems) {
        errors.push({ path: path, code: 'SCHEMA_INVALID', message: '元素数量少于 ' + node.minItems });
      }
      if (typeof node.maxItems === 'number' && value.length > node.maxItems) {
        errors.push({ path: path, code: 'SCHEMA_INVALID', message: '元素数量超过 ' + node.maxItems });
      }
      if (node.items) {
        value.forEach(function (item, index) {
          validateShape(schema, item, path + '[' + index + ']', errors);
        });
      }
    }
    if (value && typeof value === 'object' && !Array.isArray(value)) {
      var props = node.properties || {};
      (node.required || []).forEach(function (key) {
        if (!hasOwn(value, key)) {
          errors.push({ path: path + '.' + key, code: 'SCHEMA_INVALID', message: '缺少必填字段' });
        }
      });
      Object.keys(value).forEach(function (key) {
        if (!hasOwn(props, key)) {
          if (node.additionalProperties === false) {
            errors.push({ path: path + '.' + key, code: 'SCHEMA_INVALID', message: '不允许的额外字段' });
          }
          return;
        }
        var childPath = path + '.' + key;
        validateShape(schema, value[key], childPath, errors, props[key]);
      });
    }
  }

  // Wrapper carrying the resolved property schema down the recursion.
  function validateWithSchema(schema, value, path, errors, nodeOverride) {
    var node = nodeOverride || (path === '$' ? schema : resolveRef(schema, schema));
    if (!node) return;
    node = resolveRef(schema, node) || node;
    if (node.const !== undefined && !deepEqual(value, node.const)) {
      errors.push({
        path: path,
        code: isLockedPath(path) ? 'LOCKED_VALUE' : 'SCHEMA_INVALID',
        message: path === '$.schemaVersion' ? '仅支持 schemaVersion=1' : '该值为锁定常量',
      });
      return;
    }
    if (node.enum && node.enum.every(function (v) { return !deepEqual(v, value); })) {
      errors.push({ path: path, code: 'SCHEMA_INVALID', message: '取值不在允许枚举内' });
      return;
    }
    if (node.type) {
      var types = Array.isArray(node.type) ? node.type : [node.type];
      if (!types.some(function (t) { return matchesType(t, value); })) {
        errors.push({ path: path, code: 'SCHEMA_INVALID', message: '类型应为 ' + types.join(' / ') });
        return;
      }
    }
    if (typeof value === 'string') {
      if (typeof node.minLength === 'number' && value.length < node.minLength) {
        errors.push({ path: path, code: 'SCHEMA_INVALID', message: '文本过短' });
      }
      if (typeof node.maxLength === 'number' && value.length > node.maxLength) {
        errors.push({ path: path, code: 'SCHEMA_INVALID', message: '文本超过 ' + node.maxLength + ' 字符' });
      }
      if (node.pattern && !(new RegExp(node.pattern)).test(value)) {
        errors.push({ path: path, code: isLockedPath(path) ? 'LOCKED_VALUE' : 'SCHEMA_INVALID', message: '格式不符合 Schema' });
      }
    }
    if (typeof value === 'number') {
      if (typeof node.minimum === 'number' && value < node.minimum) {
        errors.push({ path: path, code: 'SCHEMA_INVALID', message: '低于最小值 ' + node.minimum });
      }
      if (typeof node.maximum === 'number' && value > node.maximum) {
        errors.push({ path: path, code: 'SCHEMA_INVALID', message: '超过最大值 ' + node.maximum });
      }
    }
    if (Array.isArray(value)) {
      if (typeof node.minItems === 'number' && value.length < node.minItems) {
        errors.push({ path: path, code: 'SCHEMA_INVALID', message: '元素数量少于 ' + node.minItems });
      }
      if (typeof node.maxItems === 'number' && value.length > node.maxItems) {
        errors.push({ path: path, code: 'SCHEMA_INVALID', message: '元素数量超过 ' + node.maxItems });
      }
      if (node.items) {
        value.forEach(function (item, index) {
          validateWithSchema(schema, item, path + '[' + index + ']', errors, node.items);
        });
      }
    }
    if (value && typeof value === 'object' && !Array.isArray(value)) {
      var props = node.properties || {};
      (node.required || []).forEach(function (key) {
        if (!hasOwn(value, key)) {
          errors.push({ path: path + '.' + key, code: 'SCHEMA_INVALID', message: '缺少必填字段' });
        }
      });
      Object.keys(value).forEach(function (key) {
        if (!hasOwn(props, key)) {
          if (node.additionalProperties === false) {
            errors.push({ path: path + '.' + key, code: 'SCHEMA_INVALID', message: '不允许的额外字段' });
          }
          return;
        }
        validateWithSchema(schema, value[key], path + '.' + key, errors, props[key]);
      });
    }
  }

  function parseHexColor(hex) {
    var m = /^#([0-9A-Fa-f]{6})([0-9A-Fa-f]{2})?$/.exec(String(hex || ''));
    if (!m) return null;
    var value = m[1];
    return {
      r: parseInt(value.slice(0, 2), 16),
      g: parseInt(value.slice(2, 4), 16),
      b: parseInt(value.slice(4, 6), 16),
      a: m[2] ? parseInt(m[2], 16) / 255 : 1,
      normalized: '#' + value.toUpperCase(),
    };
  }

  function rgbToHsl(r, g, b) {
    var rn = r / 255;
    var gn = g / 255;
    var bn = b / 255;
    var max = Math.max(rn, gn, bn);
    var min = Math.min(rn, gn, bn);
    var l = (max + min) / 2;
    var d = max - min;
    var h = 0;
    var s = 0;
    if (d !== 0) {
      s = d / (1 - Math.abs(2 * l - 1));
      if (max === rn) h = 60 * (((gn - bn) / d) % 6);
      else if (max === gn) h = 60 * ((bn - rn) / d + 2);
      else h = 60 * ((rn - gn) / d + 4);
      if (h < 0) h += 360;
    }
    return { h: h, s: s, l: l };
  }

  function hslToRgb(h, s, l) {
    var c = (1 - Math.abs(2 * l - 1)) * s;
    var hp = ((h % 360) + 360) % 360 / 60;
    var x = c * (1 - Math.abs((hp % 2) - 1));
    var r = 0;
    var g = 0;
    var b = 0;
    if (hp < 1) { r = c; g = x; }
    else if (hp < 2) { r = x; g = c; }
    else if (hp < 3) { g = c; b = x; }
    else if (hp < 4) { g = x; b = c; }
    else if (hp < 5) { r = x; b = c; }
    else { r = c; b = x; }
    var m = l - c / 2;
    return {
      r: Math.max(0, Math.min(255, Math.round((r + m) * 255))),
      g: Math.max(0, Math.min(255, Math.round((g + m) * 255))),
      b: Math.max(0, Math.min(255, Math.round((b + m) * 255))),
    };
  }

  function linearChannel(v) {
    var c = v / 255;
    return c <= 0.03928 ? c / 12.92 : Math.pow((c + 0.055) / 1.055, 2.4);
  }

  function relativeLuminance(hex) {
    var c = parseHexColor(hex);
    if (!c) return 0;
    return 0.2126 * linearChannel(c.r) + 0.7152 * linearChannel(c.g) + 0.0722 * linearChannel(c.b);
  }

  function contrastRatio(a, b) {
    var la = relativeLuminance(a);
    var lb = relativeLuminance(b);
    var hi = Math.max(la, lb);
    var lo = Math.min(la, lb);
    return (hi + 0.05) / (lo + 0.05);
  }

  function hueDelta(a, b) {
    var d = Math.abs(a - b) % 360;
    return d > 180 ? 360 - d : d;
  }

  function chromaViolation(hex) {
    var c = parseHexColor(hex);
    if (!c) return false;
    var hsl = rgbToHsl(c.r, c.g, c.b);
    return hsl.s > 0.72 || (hsl.h >= 260 && hsl.h <= 325 && hsl.s > 0.40);
  }

  var TEXT_BACKGROUND_PAIRS = [
    ['text.primary', 'textPrimary'],
    ['text.secondary', 'textSecondary'],
    ['text.muted', 'textMuted'],
    ['danger.text', 'dangerText'],
  ];
  var BACKGROUNDS = [
    'background.canvas', 'background.top', 'background.mid',
    'background.bottom', 'surface.sheet', 'surface.elevated',
  ];

  function pathParts(dotPath) {
    var parts = [];
    String(dotPath).replace(/^\$\./, '').split('.').forEach(function (part) {
      var match = /^(.*)\[(\d+)\]$/.exec(part);
      if (match) {
        if (match[1]) parts.push(match[1]);
        parts.push(match[2]);
      } else {
        parts.push(part);
      }
    });
    return parts;
  }

  function lookup(spec, dotPath) {
    var current = spec;
    var parts = pathParts(dotPath);
    for (var i = 0; i < parts.length; i++) {
      if (current == null || !hasOwn(current, parts[i])) return undefined;
      current = current[parts[i]];
    }
    return current;
  }

  function contrastPairs(spec) {
    var pairs = [];
    TEXT_BACKGROUND_PAIRS.forEach(function (entry) {
      var fg = entry[0];
      var fgHex = lookup(spec, 'palette.' + fg);
      var fgName = lookup(spec, 'appearance') === 'nightVision' ? 'nv.' + fg : fg;
      BACKGROUNDS.forEach(function (bg) {
        var bgHex = lookup(spec, 'palette.' + bg);
        var ratio = contrastRatio(fgHex, bgHex);
        pairs.push({
          foreground: fgName,
          background: bg,
          foregroundPath: '$.palette.' + fg,
          ratio: ratio,
          required: 4.5,
          passes: ratio >= 4.5,
        });
      });
    });
    var onPrimary = lookup(spec, 'palette.accent.onPrimary');
    var accent = lookup(spec, 'palette.accent.primary');
    var accentRatio = contrastRatio(onPrimary, accent);
    pairs.push({
      foreground: 'accent.onPrimary',
      background: 'accent.primary',
      foregroundPath: '$.palette.accent.onPrimary',
      ratio: accentRatio,
      required: 4.5,
      passes: accentRatio >= 4.5,
    });
    return pairs;
  }

  function paintTokenPaths(schema, prefix, spec) {
    var out = [];
    var node = resolveRef(schema, schema.$defs && schema.$defs.palette);
    if (prefix === 'palette') {
      // walk palette schema below
    } else if (prefix === 'nightVision') {
      node = resolveRef(schema, schema.$defs && schema.$defs.nightVision);
    }
    if (!node) return out;
    function walk(n, path) {
      var resolved = resolveRef(schema, n) || n;
      if (resolved.type === 'object' && resolved.properties) {
        Object.keys(resolved.properties).forEach(function (k) {
          var childPath = path + '.' + k;
          var child = resolveRef(schema, resolved.properties[k]) || resolved.properties[k];
          if (child.type === 'object') walk(child, childPath);
          else if (child.type === 'string' && /^#/.test(String(child.const || child.default || '')) || child.pattern && child.pattern.indexOf('#') >= 0) {
            var hex = lookup(spec, childPath.replace(/^\$\./, '').replace(/^palette\./, 'palette.').replace(/^nightVision\./, 'nightVision.'));
            out.push({ path: path.replace(/^palette/, 'palette') + '.' + k, hex: hex });
          }
        });
      } else if (resolved.type === 'string' && resolved.pattern && resolved.pattern.indexOf('#') >= 0) {
        out.push({ path: path, hex: lookup(spec, path.replace(/^\$\./, '')) });
      }
    }
    walk(node, '$.' + prefix);
    return out;
  }

  function inspectTheme(schema, spec) {
    var errors = [];
    validateWithSchema(schema, spec, '$', errors);
    var isNight = !!(spec && spec.appearance === 'nightVision');
    if (!isNight) {
      var guard = !spec || !spec.guards || spec.guards.chromaGuard !== false;
      if (guard) {
        Object.keys((spec && spec.palette) || {}).forEach(function () {
          // Collect palette leaves explicitly; mineral array included.
        });
        var node = resolveRef(schema, schema.$defs.palette);
        (function walk(n, path) {
          var resolved = resolveRef(schema, n) || n;
          if (resolved.type === 'object' && resolved.properties) {
            Object.keys(resolved.properties).forEach(function (k) {
              walk(resolved.properties[k], path + '.' + k);
            });
          } else if (resolved.type === 'array' && resolved.items) {
            var arr = lookup(spec, path.replace(/^\$\./, ''));
            if (Array.isArray(arr)) {
              arr.forEach(function (hex, idx) {
                if (chromaViolation(hex)) {
                  errors.push({
                    path: path + '[' + idx + ']',
                    code: 'CHROMA_GUARD_VIOLATION',
                    message: '饱和度/色相超出矿石色域锁',
                  });
                }
              });
            }
          } else if (path !== '$.palette.danger.stroke') {
            var hex = lookup(spec, path.replace(/^\$\./, ''));
            if (typeof hex === 'string' && chromaViolation(hex)) {
              errors.push({ path: path, code: 'CHROMA_GUARD_VIOLATION', message: '饱和度/色相超出矿石色域锁' });
            }
          }
        })(node, '$.palette');
      }
      contrastPairs(spec).forEach(function (pair) {
        if (!pair.passes && pair.foregroundPath !== '$.palette.danger.stroke') {
          errors.push({
            path: pair.foregroundPath,
            code: 'CONTRAST_BELOW_AA',
            message: pair.foreground + ' 对 ' + pair.background + ' 对比度 ' + pair.ratio.toFixed(2) + ':1 < 4.5:1',
            pair: pair,
          });
        }
      });
    }
    return {
      ok: errors.length === 0,
      errors: errors,
      pairs: spec ? contrastPairs(spec).map(function (p) {
        return { foreground: p.foreground, background: p.background, ratio: p.ratio, passes: p.passes };
      }) : [],
      nightVision: isNight,
    };
  }

  function setAtPath(target, path, value) {
    var parts = pathParts(path);
    var current = target;
    for (var i = 0; i < parts.length - 1; i++) {
      if (current == null || typeof current !== 'object') return false;
      current = current[parts[i]];
    }
    if (current == null || typeof current !== 'object' || !hasOwn(current, parts[parts.length - 1])) return false;
    current[parts[parts.length - 1]] = value;
    return true;
  }

  function normalizeHex(hex) {
    var text = String(hex || '').trim();
    if (!/^#[0-9A-Fa-f]{6}$/.test(text) && !/^#[0-9A-Fa-f]{8}$/.test(text)) return null;
    return text.toUpperCase();
  }

  function mixHex(fromHex, toHex, t) {
    var a = parseHexColor(fromHex);
    var b = parseHexColor(toHex);
    if (!a || !b) return '#000000';
    function lerp(x, y) { return Math.round(x + (y - x) * t); }
    function h2(v) { return v.toString(16).padStart(2, '0'); }
    return '#' + h2(lerp(a.r, b.r)) + h2(lerp(a.g, b.g)) + h2(lerp(a.b, b.b));
  }

  function themePack(spec, exportedAt) {
    return { kind: 'stardust-theme', schemaVersion: 1, exportedAt: exportedAt || Date.now(), spec: spec };
  }

  return {
    MAX_THEME_BYTES: MAX_THEME_BYTES,
    MAX_PACK_BYTES: MAX_PACK_BYTES,
    StrictJsonError: StrictJsonError,
    parseStrictJson: parseStrictJson,
    clone: clone,
    deepEqual: deepEqual,
    validateWithSchema: validateWithSchema,
    inspectTheme: inspectTheme,
    contrastPairs: contrastPairs,
    contrastRatio: contrastRatio,
    chromaViolation: chromaViolation,
    parseHexColor: parseHexColor,
    rgbToHsl: rgbToHsl,
    hslToRgb: hslToRgb,
    relativeLuminance: relativeLuminance,
    hueDelta: hueDelta,
    setAtPath: setAtPath,
    normalizeHex: normalizeHex,
    mixHex: mixHex,
    themePack: themePack,
    isLockedPath: isLockedPath,
    hasOwn: hasOwn,
    lookup: lookup,
  };
});
