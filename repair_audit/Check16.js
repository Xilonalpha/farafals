    function logBounds(values, defaultMin, defaultMax) {
      let lo = Math.log10(defaultMin), hi = Math.log10(defaultMax);
      for (const v of values) {
        if (!Number.isFinite(v) || v <= 0) continue;
        const l = Math.log10(v);
        lo = Math.min(lo, l + Math.log10(0.8));
        hi = Math.max(hi, l + Math.log10(1.25));
      }
      return [lo, hi];
    }

    function buildLogTicks(minV, maxV) {
      const ticks = [];
      const minPow = Math.floor(Math.log10(minV));
      const maxPow = Math.ceil(Math.log10(maxV));
      for (let p = minPow; p <= maxPow; p++) {
        const base = Math.pow(10, p);
        if (Number.isFinite(base) && base > 0 && base >= minV * 0.99 && base <= maxV * 1.01) ticks.push(base);
        const half = base * 3;
        if (Number.isFinite(half) && half > 0 && ticks.length < 7 && half >= minV * 0.99 && half <= maxV * 1.01) ticks.push(half);
      }
      return ticks.sort((a, b) => a - b);
    }


const assert=require('node:assert/strict'); for(const a of [[],[Number.MIN_VALUE,Number.MAX_VALUE],Array(200000).fill(5)]){const [lo,hi]=logBounds(a,.1,1500);assert(Number.isFinite(lo)&&Number.isFinite(hi)&&lo<hi);for(const t of buildLogTicks(Math.max(Number.MIN_VALUE,10**lo),Math.min(Number.MAX_VALUE,10**hi)))assert(Number.isFinite(t)&&t>0);} console.log('3/3 JS regression cases PASS');