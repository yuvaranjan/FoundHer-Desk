(function () {
  if (window.__foundHerInitialized) return;
  window.__foundHerInitialized = true;
  window.__foundHerBusy = false;

  const STYLE_ID = 'foundher-autofill-style';
  function ensureStyles() {
    if (document.getElementById(STYLE_ID)) return;
    const style = document.createElement('style');
    style.id = STYLE_ID;
    style.textContent = `
      .foundher-highlight {
        outline: 3px solid #0F766E !important;
        box-shadow: 0 0 0 6px rgba(15, 118, 110, 0.22) !important;
        transition: outline 0.2s ease, box-shadow 0.2s ease;
      }
      .foundher-checkpoint {
        outline: 3px solid #B45309 !important;
        box-shadow: 0 0 0 6px rgba(180, 83, 9, 0.28) !important;
      }
    `;
    (document.head || document.documentElement).appendChild(style);
  }

  function highlight(el, isCheckpoint) {
    ensureStyles();
    document.querySelectorAll('.foundher-highlight,.foundher-checkpoint').forEach((n) => {
      n.classList.remove('foundher-highlight', 'foundher-checkpoint');
    });
    if (!el) return;
    el.classList.add(isCheckpoint ? 'foundher-checkpoint' : 'foundher-highlight');
    try {
      el.scrollIntoView({ behavior: 'smooth', block: 'center' });
    } catch (_) {}
  }

  const sleep = (ms) => new Promise((resolve) => setTimeout(resolve, ms));

  function isVisible(el) {
    if (!el) return false;
    const rect = el.getBoundingClientRect();
    const style = window.getComputedStyle(el);
    return (
      rect.width > 0 &&
      rect.height > 0 &&
      style.visibility !== 'hidden' &&
      style.display !== 'none'
    );
  }

  function notifyStatus(msg) {
    if (window.FoundHerBridge) {
      window.FoundHerBridge.onStatus(msg);
    }
  }

  function notifyCheckpoint(type, ta, tanglish, en) {
    if (window.FoundHerBridge) {
      window.FoundHerBridge.onCheckpoint(type, ta, tanglish, en);
    }
  }

  function setNativeValue(el, value) {
    if (!el || value === undefined || value === null) return false;
    const strVal = String(value);
    if (el.value === strVal) return false;
    const proto = el.tagName === 'TEXTAREA'
      ? window.HTMLTextAreaElement.prototype
      : window.HTMLInputElement.prototype;
    const descriptor = Object.getOwnPropertyDescriptor(proto, 'value');
    if (descriptor && descriptor.set) {
      descriptor.set.call(el, strVal);
    } else {
      el.value = strVal;
    }
    el.dispatchEvent(new Event('input', { bubbles: true }));
    el.dispatchEvent(new Event('change', { bubbles: true }));
    el.dispatchEvent(new Event('blur', { bubbles: true }));
    highlight(el, false);
    return true;
  }

  function selectOptionFuzzy(selectEl, query) {
    if (!selectEl || !query) return false;
    const q = String(query).toLowerCase().trim();
    if (!q) return false;
    const opts = Array.from(selectEl.options || []).filter(
      (o) => o.value && o.value !== 'null' && !o.text.toLowerCase().startsWith('select')
    );
    if (!opts.length) return false;

    let match =
      opts.find((o) => o.value.toLowerCase() === q || o.text.toLowerCase().trim() === q) ||
      opts.find((o) => o.text.toLowerCase().startsWith(q)) ||
      opts.find((o) => o.text.toLowerCase().includes(q));

    if (!match) {
      const tokens = q.split(/\s+/).filter((t) => t.length >= 3);
      let bestScore = 0;
      for (const o of opts) {
        const txt = o.text.toLowerCase();
        const score = tokens.reduce((acc, t) => acc + (txt.includes(t) ? 1 : 0), 0);
        if (score > bestScore) {
          bestScore = score;
          match = o;
        }
      }
      if (bestScore === 0) match = null;
    }
    if (!match) return false;
    if (selectEl.value === match.value) return false;
    selectEl.value = match.value;
    selectEl.dispatchEvent(new Event('change', { bubbles: true }));
    selectEl.dispatchEvent(new Event('blur', { bubbles: true }));
    highlight(selectEl, false);
    return true;
  }

  async function waitForSelectPopulated(selector, timeoutMs = 4000) {
    const start = Date.now();
    while (Date.now() - start < timeoutMs) {
      const sel = document.querySelector(selector);
      if (sel && isVisible(sel)) {
        const validOpts = Array.from(sel.options || []).filter(
          (o) => o.value && o.value !== 'null' && !o.text.toLowerCase().startsWith('select')
        );
        if (validOpts.length > 0) return sel;
      }
      await sleep(250);
    }
    return document.querySelector(selector);
  }

  function clickRadioByAdjacentText(name, keyword) {
    const radios = Array.from(document.querySelectorAll(`input[type="radio"][name="${name}"], input[type="radio"][formcontrolname="${name}"]`));
    const kw = keyword.toLowerCase();
    for (const r of radios) {
      const parentTxt = ((r.parentElement && r.parentElement.innerText) || '').toLowerCase();
      const nextTxt = (r.nextSibling && r.nextSibling.textContent ? r.nextSibling.textContent : '').toLowerCase();
      if (nextTxt.includes(kw) || parentTxt.includes(kw)) {
        if (!r.checked) r.click();
        highlight(r, false);
        return true;
      }
    }
    return false;
  }

  function detectHumanCheckpoint() {
    const inputs = Array.from(document.querySelectorAll('input, textarea')).filter(isVisible);
    for (const inp of inputs) {
      const meta = [
        inp.id, inp.name, inp.getAttribute('formcontrolname'),
        inp.getAttribute('placeholder'), inp.getAttribute('aria-label')
      ].join(' ').toLowerCase();

      if (meta.includes('captcha') && !inp.value.trim()) {
        highlight(inp, true);
        notifyCheckpoint(
          'CAPTCHA',
          'திரையில் உள்ள CAPTCHA குறியீட்டை நீங்களே தட்டச்சு செய்யவும்.',
          'Screen-la theriyura CAPTCHA code-a neengale type pannunga.',
          'Please type the CAPTCHA shown on the screen, then tap Done.'
        );
        return true;
      }
      if ((meta.includes('otp') || meta.includes('one time password')) && !inp.value.trim()) {
        highlight(inp, true);
        notifyCheckpoint(
          'OTP',
          'உங்கள் கைபேசிக்கு வந்த OTP எண்ணை நீங்களே உள்ளிடவும்.',
          'Unga mobile-ku vandha OTP-a neengale enter pannunga.',
          'Please enter the mobile/email OTP directly, then tap Done.'
        );
        return true;
      }
      if (inp.type === 'password' && !inp.value.trim()) {
        highlight(inp, true);
        notifyCheckpoint(
          'PASSWORD',
          'FoSCoS கணக்கிற்கான கடவுச்சொல்லை (Password) நீங்களே உள்ளிடவும்.',
          'Unga FoSCoS account password-a neengale type pannunga.',
          'Please enter or create your FoSCoS password, then tap Done.'
        );
        return true;
      }
    }

    const buttons = Array.from(document.querySelectorAll('button, a, input[type="submit"], input[type="button"]')).filter(isVisible);
    for (const btn of buttons) {
      const txt = ((btn.innerText || btn.value || btn.textContent || '')).toLowerCase().trim();
      if (
        txt.includes('pay now') ||
        txt.includes('make payment') ||
        txt.includes('proceed to pay') ||
        txt.includes('final submit') ||
        txt === 'pay'
      ) {
        highlight(btn, true);
        notifyCheckpoint(
          'PAYMENT',
          'விண்ணப்பத்தைச் சரிபார்த்து ₹100 கட்டணம் மற்றும் இறுதி சமர்ப்பிப்பை நீங்களே உறுதிப்படுத்தவும்.',
          'Ella details-um check panni Rs.100 payment & final submit-a neengale pannunga.',
          'Please review and confirm the Rs. 100 payment / final submission yourself.'
        );
        return true;
      }
    }
    return false;
  }

  function todayDdMmYyyy() {
    const d = new Date();
    const dd = String(d.getDate()).padStart(2, '0');
    const mm = String(d.getMonth() + 1).padStart(2, '0');
    const yyyy = d.getFullYear();
    return `${dd}-${mm}-${yyyy}`;
  }

  async function handleHomeAndJurisdiction(url) {
    // Stage A: Home screen (pick deepest matching element so Angular click listener inside .small-box fires)
    const homeMatches = Array.from(document.querySelectorAll('a, button, p, b, span, div')).filter(isVisible).filter((el) => {
      const t = (el.innerText || '').trim().toLowerCase().replace(/\s+/g, ' ');
      return t === 'apply for new license/registration';
    });
    const homeCard = homeMatches.length ? homeMatches[homeMatches.length - 1] : null;
    if (homeCard && !url.includes('apply-for-lic-and-reg') && !url.includes('open-')) {
      highlight(homeCard, false);
      notifyStatus('Opening Apply for New License/Registration...');
      homeCard.click();
      return true;
    }

    // Stage B: Where is the premise of operation? -> General
    if (url.includes('apply-for-lic-and-reg')) {
      const genMatches = Array.from(document.querySelectorAll('a, button, p, b, span, div')).filter(isVisible).filter((el) => {
        return (el.innerText || '').trim().toLowerCase() === 'general';
      });
      const generalTile = genMatches.length ? genMatches[genMatches.length - 1] : null;
      if (generalTile) {
        highlight(generalTile, false);
        notifyStatus('Selecting General premises...');
        generalTile.click();
        return true;
      }
    }
    return false;
  }

  async function handleEligibilityScreen(profile) {
    // Stage C: /public/fbo/open-eligibility/N
    const stateSel = document.querySelector('select');
    if (stateSel && isVisible(stateSel)) {
      const targetState = profile.state || 'Tamil Nadu';
      const changed = selectOptionFuzzy(stateSel, targetState);
      if (changed) {
        notifyStatus(`Selected State: ${targetState}`);
        await sleep(1400);
      }
    }

    const kobGroup = (profile.kob_group || 'Manufacturer').toLowerCase();
    const kobBarButtons = Array.from(document.querySelectorAll('button.w3-bar-item, button')).filter(isVisible);
    const groupBtn = kobBarButtons.find((b) => (b.innerText || '').toLowerCase().includes(kobGroup));
    if (groupBtn) {
      // Check if sub-items are already visible; if not, click group header
      const desiredSub = (profile.kind_of_business || '').toLowerCase();
      let subEl = Array.from(document.querySelectorAll('a, button, div, label, span')).filter(isVisible).find((el) => {
        const t = (el.innerText || '').trim().toLowerCase();
        return t.length > 0 && t.length < 130 && desiredSub && t.startsWith(desiredSub);
      });
      if (!subEl) {
        highlight(groupBtn, false);
        notifyStatus(`Opening ${profile.kob_group}...`);
        groupBtn.click();
        await sleep(800);
      }

      const subMatches = Array.from(document.querySelectorAll('a, button, p, b, label, span, div')).filter(isVisible).filter((el) => {
        const t = (el.innerText || '').trim().toLowerCase().replace(/\s+/g, ' ');
        return t.length > 0 && t.length < 130 && desiredSub && (t === desiredSub || t.startsWith(desiredSub) || t.includes(desiredSub));
      });
      subEl = subMatches.length ? subMatches[subMatches.length - 1] : null;

      if (subEl) {
        // Expand sub-bar if radios/checkboxes under it are not yet shown
        const hasVisibleRegControl = () => {
          const radios = Array.from(document.querySelectorAll('input[type="radio"]')).filter(isVisible);
          if (radios.some((r) => ((r.closest('label') || r.parentElement || {}).innerText || '').toLowerCase().includes('[registration]'))) {
            return true;
          }
          const cbs = Array.from(document.querySelectorAll('input[type="checkbox"]')).filter(isVisible);
          return cbs.length > 0;
        };
        if (!hasVisibleRegControl()) {
          highlight(subEl, false);
          notifyStatus(`Selecting ${profile.kind_of_business}...`);
          subEl.click();
          await sleep(800);
        }

        // Select the [Registration] radio (NEVER State/Central License!)
        const radios = Array.from(document.querySelectorAll('input[type="radio"]')).filter(isVisible);
        let picked = false;
        for (const r of radios) {
          const txt = ((r.closest('label') || r.parentElement || {}).innerText || '').toLowerCase();
          if (txt.includes('[registration]') || (txt.includes('upto') && !txt.includes('more than'))) {
            if (!r.checked) r.click();
            highlight(r, false);
            picked = true;
            break;
          }
        }
        if (!picked) {
          const cbs = Array.from(document.querySelectorAll('input[type="checkbox"]')).filter(isVisible);
          if (cbs.length > 0 && !cbs[0].checked) {
            cbs[0].click();
            picked = true;
          }
        }

        if (picked) {
          await sleep(500);
          const proceedBtn = Array.from(document.querySelectorAll('button, a, input[type="button"], input[type="submit"]')).filter(isVisible).find(
            (b) => (b.innerText || b.value || '').trim().toLowerCase() === 'proceed'
          );
          if (proceedBtn) {
            highlight(proceedBtn, false);
            notifyStatus('Proceeding to eligibility check...');
            proceedBtn.click();
            return true;
          }
        }
      }
    }
    return false;
  }

  async function handleViewEligibilityScreen() {
    const link = Array.from(document.querySelectorAll('a, button, input[type="button"], input[type="submit"]')).filter(isVisible).find((el) => {
      const t = (el.innerText || el.value || '').toLowerCase();
      return t.includes('click here to proceed') || t.includes('click here to apply for registration');
    });
    if (link) {
      highlight(link, false);
      notifyStatus('Opening Form A...');
      link.click();
      return true;
    }
    return false;
  }

  function getSelectOptions(sel) {
    if (!sel) return [];
    return Array.from(sel.options || [])
      .filter((o) => o.value && o.value !== 'null' && !o.text.toLowerCase().startsWith('select'))
      .map((o) => ({ value: o.value, text: o.text.trim() }));
  }

  function getSavedFoodRows() {
    const prodSel = document.querySelector('select[formcontrolname="fboProduct"]');
    const foodTable = prodSel ? prodSel.closest('table') : null;
    const rows = foodTable
      ? Array.from(foodTable.querySelectorAll('tr'))
      : Array.from(document.querySelectorAll('table tr'));
    return rows.filter((tr) =>
      !tr.closest('.w3-modal') &&
      !tr.querySelector('select[formcontrolname="fboProduct"]') &&
      isVisible(tr) &&
      /\b\d{2}\s*-/.test((tr.innerText || '').trim())
    );
  }

  function getSavedFoodRowsText() {
    return getSavedFoodRows()
      .map((tr) => (tr.innerText || '').toLowerCase())
      .join(' ');
  }

  function hasSavedFoodRow() {
    return getSavedFoodRows().length > 0;
  }

  function expandFoodKeywords(text) {
    const lower = String(text || '').toLowerCase();
    const baseTokens = lower.split(/[^a-z0-9]+/).filter((t) => t.length >= 3);
    const synonymGroups = [
      { triggers: ['pickle', 'pickles', 'oorugai', 'urugai', 'achaar', 'achar'], adds: ['pickles', 'pickle', 'vegetable', 'fruit', 'mixed', 'brine'] },
      { triggers: ['podi', 'masala', 'spice', 'spices', 'chilli', 'chili', 'turmeric', 'powder', 'sambar', 'rasam', 'pepper', 'coriander'], adds: ['herbs', 'spices', 'seasonings', 'condiments', 'masala', 'powder', 'culinary'] },
      { triggers: ['snack', 'snacks', 'murukku', 'chips', 'mixture', 'namkeen', 'sev', 'thattai'], adds: ['snacks', 'namkeen', 'ready-to-eat', 'savoury'] },
      { triggers: ['sweet', 'sweets', 'laddu', 'ladoo', 'mithai', 'halwa', 'mysore', 'jangiri'], adds: ['confectionery', 'sweets', 'indian', 'sugar'] },
      { triggers: ['jam', 'jelly', 'squash', 'juice', 'marmalade', 'pulp'], adds: ['jam', 'jelly', 'squash', 'fruit', 'juice'] },
      { triggers: ['papad', 'appalam', 'vadam', 'fryums'], adds: ['papad', 'cereal'] },
      { triggers: ['cake', 'brownie', 'brownies', 'cookie', 'cookies', 'biscuit', 'biscuits', 'bread', 'bakery'], adds: ['bakery', 'biscuit', 'cake', 'bread', 'pastry'] },
      { triggers: ['honey'], adds: ['honey'] },
      { triggers: ['ghee', 'paneer', 'curd', 'milk', 'butter', 'cheese', 'dairy'], adds: ['dairy', 'milk', 'ghee', 'paneer', 'butter'] },
    ];
    const extraTokens = [];
    for (const grp of synonymGroups) {
      if (grp.triggers.some((trig) => lower.includes(trig))) {
        extraTokens.push(...grp.adds);
      }
    }
    return {
      primary: Array.from(new Set([...baseTokens, ...extraTokens])),
      synonyms: Array.from(new Set(extraTokens)),
    };
  }

  function scoreTextAgainstKeywords(candidateText, keywords, bonusTokens = []) {
    const lower = String(candidateText || '').toLowerCase();
    let score = 0;
    for (const tok of keywords.synonyms || []) {
      if (lower.includes(tok)) score += 4;
    }
    for (const tok of keywords.primary || []) {
      if (lower.includes(tok)) score += 2;
    }
    for (const tok of bonusTokens) {
      if (tok.length >= 3 && lower.includes(tok)) score += 1;
    }
    return score;
  }

  function selectBestOptionByKeywords(selectEl, productDesc, fallbackLabel) {
    const opts = getSelectOptions(selectEl);
    if (!opts.length) return false;
    const keywords = expandFoodKeywords(productDesc);
    const fallbackTokens = String(fallbackLabel || '').toLowerCase().split(/[^a-z0-9]+/).filter((t) => t.length >= 3);

    let bestOpt = null;
    let bestScore = -1;
    for (const o of opts) {
      const s = scoreTextAgainstKeywords(o.text, keywords, fallbackTokens);
      if (s > bestScore) {
        bestScore = s;
        bestOpt = o;
      }
    }
    const chosen = bestScore > 0 && bestOpt ? bestOpt : opts[0];
    if (!chosen) return false;
    selectEl.value = chosen.value;
    selectEl.dispatchEvent(new Event('change', { bubbles: true }));
    selectEl.dispatchEvent(new Event('blur', { bubbles: true }));
    highlight(selectEl, false);
    return true;
  }

  async function waitForVisibleProductModal(timeoutMs = 3500) {
    const start = Date.now();
    while (Date.now() - start < timeoutMs) {
      const modals = Array.from(document.querySelectorAll('.w3-modal-content')).filter((m) =>
        isVisible(m) && m.querySelector('table tr input[type="checkbox"]')
      );
      if (modals.length > 0) return modals[modals.length - 1];
      await sleep(200);
    }
    return null;
  }

  async function selectManufacturerProductsInModal(profile, cat) {
    const addProdBtn = Array.from(document.querySelectorAll('a, button, input[type="button"]'))
      .filter(isVisible)
      .find((el) => (el.innerText || el.value || '').toLowerCase().includes('add/edit product'));
    if (!addProdBtn) return false;

    highlight(addProdBtn, false);
    notifyStatus('Selecting standardized food product...');
    addProdBtn.click();

    const modalBox = await waitForVisibleProductModal(3500);
    if (!modalBox) return false;

    const rows = Array.from(modalBox.querySelectorAll('table tr')).filter((tr) =>
      tr.querySelector('input[type="checkbox"]')
    );
    if (rows.length > 0) {
      const keywords = expandFoodKeywords(profile.products_description || '');
      const fallbackTokens = String(cat && cat.official_name ? cat.official_name : '')
        .toLowerCase()
        .split(/[^a-z0-9]+/)
        .filter((t) => t.length >= 3);

      let bestRow = null;
      let bestScore = 0;
      for (const tr of rows) {
        const s = scoreTextAgainstKeywords(tr.innerText || '', keywords, fallbackTokens);
        if (s > bestScore) {
          bestScore = s;
          bestRow = tr;
        }
      }
      const targetRow = bestRow || rows[0];
      const cb = targetRow.querySelector('input[type="checkbox"]');
      if (cb) {
        if (!cb.checked) cb.click();
        highlight(cb, false);
      }
    }

    await sleep(300);
    const submitBtn = Array.from(modalBox.querySelectorAll('button.w3-btn, button[type="submit"], button'))
      .filter(isVisible)
      .find((b) => (b.innerText || b.value || '').trim().toLowerCase() === 'submit');
    if (submitBtn) {
      submitBtn.click();
      await sleep(900);
    }
    return true;
  }

  function scanUnfilledFormAField() {
    const savedFoodPresent = hasSavedFoodRow();
    const checks = [
      { sel: 'input[formcontrolname="companyName"]', label: 'Business / Applicant Name', type: 'text' },
      { sel: 'select[formcontrolname="districtPremises"]', label: 'District', type: 'select' },
      { sel: 'select[formcontrolname="talukPremises"]', label: 'Sub-Division / Corporation Ward', type: 'select' },
      { sel: 'select[formcontrolname="villagePremises"]', label: 'Village / Town', type: 'select' },
      { sel: 'input[formcontrolname="addressPremises"]', label: 'Premises Address', type: 'text' },
      { sel: 'input[formcontrolname="pincodePremises"]', label: 'Pin Code', type: 'text' },
      { sel: 'input[formcontrolname="contactMobile"]', label: '10-Digit Mobile Number', type: 'text' },
      { sel: 'input[formcontrolname="contactPerson"]', label: 'Contact Person Name', type: 'text' },
      { sel: 'input[formcontrolname="noOfYears"]', label: 'No. of Years (1 to 5)', type: 'text' },
      { sel: 'select[formcontrolname="subFoodCategory"]', label: 'Sub-Food Category', type: 'select' },
    ];

    for (const item of checks) {
      if (item.sel === 'select[formcontrolname="subFoodCategory"]' && savedFoodPresent) continue;
      const el = document.querySelector(item.sel);
      if (!el || !isVisible(el) || el.disabled) continue;
      if (item.type === 'select') {
        const val = (el.value || '').trim();
        if (!val || val === 'null' || val === 'undefined') {
          const opts = getSelectOptions(el);
          if (opts.length > 0) {
            return { selector: item.sel, label: item.label, fieldType: 'select', options: opts, element: el };
          }
        }
      } else if (!el.value || !el.value.trim()) {
        return { selector: item.sel, label: item.label, fieldType: 'text', options: [], element: el };
      }
    }
    return null;
  }

  async function handleFormAScreen(profile) {
    let filled = 0;

    // 1. Applicant Details
    const companyInp = document.querySelector('input[formcontrolname="companyName"]');
    if (companyInp && !companyInp.value.trim()) {
      if (setNativeValue(companyInp, profile.business_name || profile.applicant_name || '')) filled++;
    }

    const turnoverInp = document.querySelector('input[formcontrolname="fboTurnover"]');
    if (turnoverInp && !turnoverInp.value.trim()) {
      if (setNativeValue(turnoverInp, String(profile.annual_turnover_inr || 300000))) filled++;
    }

    // Designation radio (Individual / Proprieter)
    const targetDesig = (profile.designation || '').toLowerCase().includes('propriet') ? 'propriet' : 'individual';
    clickRadioByAdjacentText('designation', targetDesig);

    // PAN or "I do not posses PAN"
    const panInp = document.querySelector('input[formcontrolname="panNo"]');
    const noPanCb = document.querySelector('input[formcontrolname="isAvailablePanFlag"]');
    if (profile.pan_number && panInp && !panInp.value.trim()) {
      if (setNativeValue(panInp, profile.pan_number)) filled++;
    } else if (!profile.pan_number && noPanCb && isVisible(noPanCb) && !noPanCb.checked) {
      noPanCb.click();
      filled++;
    }

    // 2. Premises Address
    const addrInp = document.querySelector('input[formcontrolname="addressPremises"]');
    if (addrInp && !addrInp.value.trim() && profile.premises_address) {
      if (setNativeValue(addrInp, profile.premises_address)) filled++;
    }

    const pinInp = document.querySelector('input[formcontrolname="pincodePremises"]');
    if (pinInp && !pinInp.value.trim() && profile.pincode) {
      if (setNativeValue(pinInp, profile.pincode)) filled++;
    }

    const lmInp = document.querySelector('input[formcontrolname="landmarkPremises"]');
    if (lmInp && !lmInp.value.trim() && profile.landmark) {
      if (setNativeValue(lmInp, profile.landmark)) filled++;
    }

    // Cascading District -> Sub-Division (talukPremises) -> Village (villagePremises)
    const distSel = document.querySelector('select[formcontrolname="districtPremises"]');
    if (distSel && profile.district && (!distSel.value || distSel.value === 'null')) {
      if (selectOptionFuzzy(distSel, profile.district)) {
        filled++;
        await sleep(1200);
      }
    }

    const talukSel = await waitForSelectPopulated('select[formcontrolname="talukPremises"]', 3500);
    if (talukSel && (!talukSel.value || talukSel.value === 'null')) {
      const subQuery = profile.sub_division || profile.village_or_ward || '';
      if (subQuery && selectOptionFuzzy(talukSel, subQuery)) {
        filled++;
        await sleep(1000);
      }
    }

    const villageSel = await waitForSelectPopulated('select[formcontrolname="villagePremises"]', 6000);
    if (villageSel && (!villageSel.value || villageSel.value === 'null')) {
      const vOpts = getSelectOptions(villageSel);
      if (vOpts.length === 1) {
        villageSel.value = vOpts[0].value;
        villageSel.dispatchEvent(new Event('change', { bubbles: true }));
        villageSel.dispatchEvent(new Event('blur', { bubbles: true }));
        highlight(villageSel, false);
        filled++;
        await sleep(400);
      } else if (profile.village_or_ward && selectOptionFuzzy(villageSel, profile.village_or_ward)) {
        filled++;
        await sleep(400);
      }
    }

    // Correspondence Same as Premises -> click Yes ONLY once Premises Address & Village are filled
    const premisesComplete = !!(
      addrInp && addrInp.value.trim() &&
      pinInp && pinInp.value.trim() &&
      distSel && distSel.value && distSel.value !== 'null' &&
      talukSel && talukSel.value && talukSel.value !== 'null' &&
      villageSel && villageSel.value && villageSel.value !== 'null'
    );
    if (premisesComplete && profile.correspondence_same_as_premises !== false) {
      const corrRadios = Array.from(document.querySelectorAll('input[formcontrolname="correspondenceAddressFlag"]'));
      if (corrRadios.length > 0 && !corrRadios[0].checked) {
        corrRadios[0].click();
        filled++;
        await sleep(500);
      }
    }

    // 3. Contact Details
    const mobInp = document.querySelector('input[formcontrolname="contactMobile"]');
    if (mobInp && !mobInp.value.trim() && profile.mobile) {
      if (setNativeValue(mobInp, profile.mobile)) filled++;
    }

    const emailInp = document.querySelector('input[formcontrolname="contactEmail"]');
    if (emailInp && !emailInp.value.trim() && profile.email) {
      if (setNativeValue(emailInp, profile.email)) filled++;
    }

    const cpInp = document.querySelector('input[formcontrolname="contactPerson"]');
    if (cpInp && !cpInp.value.trim()) {
      const cpName = profile.contact_person_name || profile.applicant_name || '';
      if (cpName && setNativeValue(cpInp, cpName)) filled++;
    }

    // 4. Years
    const yrsInp = document.querySelector('input[formcontrolname="noOfYears"]');
    if (yrsInp && !yrsInp.value.trim()) {
      if (setNativeValue(yrsInp, String(profile.registration_years || 1))) filled++;
    }

    // 5. Food Categories + Save & Add (a#lnkAdd)
    const prodSel = document.querySelector('select[formcontrolname="fboProduct"]');
    const cats = Array.isArray(profile.food_categories) ? profile.food_categories : [];

    if (prodSel && cats.length > 0) {
      for (const cat of cats) {
        const code = String(cat.code || '').trim();
        if (!code) continue;
        // Recompute visible saved non-modal rows each iteration so added categories are never duplicated
        const addedRowsText = getSavedFoodRowsText();
        if (addedRowsText.includes(`${code} -`) || addedRowsText.includes(`${code}-`)) continue;

        const opts = Array.from(prodSel.options || []);
        const match = opts.find((o) => {
          const t = o.text.trim();
          return t.startsWith(`${code} -`) || t.startsWith(`${code}-`);
        });
        if (match) {
          prodSel.value = match.value;
          prodSel.dispatchEvent(new Event('change', { bubbles: true }));
          prodSel.dispatchEvent(new Event('blur', { bubbles: true }));
          highlight(prodSel, false);
          await sleep(900);

          // Manufacturer Form A shows Sub-Food Category, Add/Edit Product modal & Kind of Business dropdown
          const subFoodSel = document.querySelector('select[formcontrolname="subFoodCategory"]');
          if (subFoodSel && isVisible(subFoodSel)) {
            await waitForSelectPopulated('select[formcontrolname="subFoodCategory"]', 3000);
            selectBestOptionByKeywords(subFoodSel, profile.products_description || '', cat.official_name || '');
            await sleep(800);
          }

          await selectManufacturerProductsInModal(profile, cat);

          const kobTypeSel = document.querySelector('select[formcontrolname="kindOfBusinessType"]');
          if (kobTypeSel && isVisible(kobTypeSel)) {
            selectOptionFuzzy(kobTypeSel, profile.manufacturer_role || 'Manufacturer');
            await sleep(400);
          }

          const addBtn = document.getElementById('lnkAdd') || Array.from(document.querySelectorAll('a, button')).find(
            (e) => (e.innerText || '').trim().toLowerCase() === 'save & add'
          );
          if (addBtn) {
            addBtn.click();
            filled++;
            await sleep(1000);
          }
        }
      }
    }

    // 6. Other Details
    const startInp = document.querySelector('input[formcontrolname="businessStartDate"]');
    if (startInp && !startInp.value.trim()) {
      if (setNativeValue(startInp, profile.intended_start_date || todayDdMmYyyy())) filled++;
    }

    const ws = (profile.water_source || 'Public').toLowerCase();
    const wsEl =
      ws.includes('private') ? document.getElementById('watersupplyPrivate') :
      ws.includes('other') ? document.getElementById('watersupplyOther') :
      ws.includes('n/a') ? document.getElementById('watersupplyN/A') :
      document.getElementById('watersupplypublic');
    if (wsEl && !wsEl.checked) {
      wsEl.click();
      filled++;
    }

    const elecEl = profile.uses_electric_power
      ? document.getElementById('rdbElecPowerY')
      : document.getElementById('rdbElecPowerN');
    if (elecEl && !elecEl.checked) {
      elecEl.click();
      await sleep(300);
    }
    if (profile.uses_electric_power) {
      const loadInp = document.querySelector('input[formcontrolname="sanctionLoad"], input[formcontrolname="electricityLoadHP"], input[name*="Load" i], input[formcontrolname*="Load" i]');
      if (loadInp && isVisible(loadInp) && !loadInp.value.trim()) {
        setNativeValue(loadInp, '1');
      }
    }

    // 7. Check for any still-unfilled mandatory Form A field -> ask live via Voice!
    const missing = scanUnfilledFormAField();
    if (missing) {
      highlight(missing.element, true);
      if (window.FoundHerBridge && window.FoundHerBridge.onMissingField) {
        window.FoundHerBridge.onMissingField(
          missing.selector,
          missing.label,
          missing.fieldType,
          JSON.stringify(missing.options)
        );
      } else {
        notifyStatus(`Need input for: ${missing.label}`);
      }
      return true;
    }

    // 8. All Form A fields filled -> pause cleanly at declaration / Save & Next
    const declCb = document.querySelector('input[name="gstAndPremises"]');
    if (declCb) highlight(declCb, true);
    notifyCheckpoint(
      'REVIEW_FORM_A',
      'Form A விவரங்கள் அனைத்தும் நிரப்பப்பட்டன! சரிபார்த்து உறுதிப்படுத்தி Save & Next அழுத்தவும்.',
      'Form A ella details-um fill aayiduchu! Check pannitu tick pottu Save & Next press pannunga.',
      'All Form A details are filled! Review the page, tick the declaration box, and tap Save & Next.'
    );
    return true;
  }

  async function handleFileUploads(profile) {
    const fileInputs = Array.from(document.querySelectorAll('input[type="file"]'));
    for (const fInp of fileInputs) {
      if (fInp.files && fInp.files.length > 0) continue;
      const rowTxt = ((fInp.closest('tr, .form-group, .row, div') || {}).innerText || '').toLowerCase();
      let slot = null;
      if (rowTxt.includes('photo') && profile.has_passport_photo) slot = 'passport_photo';
      else if ((rowTxt.includes('identity') || rowTxt.includes('id proof') || rowTxt.includes('pan') || rowTxt.includes('aadhaar')) && profile.has_id_proof) slot = 'id_proof';
      else if ((rowTxt.includes('noc') || rowTxt.includes('no objection')) && profile.has_noc_pdf) slot = 'noc_pdf';
      else if ((rowTxt.includes('address') || rowTxt.includes('premises') || rowTxt.includes('electricity')) && profile.has_address_proof) slot = 'address_proof';

      if (slot && window.FoundHerBridge) {
        window.FoundHerBridge.prepareFileSlot(slot);
        notifyStatus(`Attaching ${slot.replace('_', ' ')}...`);
        fInp.click();
        return true;
      }
    }
    return false;
  }

  window.__foundHerRunAutofill = async function (profileJson) {
    if (window.__foundHerBusy) return;
    window.__foundHerBusy = true;
    try {
      const profile = typeof profileJson === 'string' ? JSON.parse(profileJson) : profileJson;
      if (detectHumanCheckpoint()) return;

      const url = window.location.href;
      if (url.includes('/public/fbo/open-register')) {
        await handleFormAScreen(profile);
        return;
      }
      if (url.includes('/public/fbo/open-view-eligibility')) {
        await handleViewEligibilityScreen();
        return;
      }
      if (url.includes('/public/fbo/open-eligibility')) {
        await handleEligibilityScreen(profile);
        return;
      }
      if (await handleHomeAndJurisdiction(url)) return;
      if (await handleFileUploads(profile)) return;
    } catch (err) {
      notifyStatus(`Autofill note: ${err && err.message ? err.message : err}`);
    } finally {
      window.__foundHerBusy = false;
    }
  };

  window.__foundHerFillSingleField = async function (selector, value, fieldType, profileJson) {
    const el = document.querySelector(selector);
    if (el) {
      if (fieldType === 'select') {
        el.value = value;
        el.dispatchEvent(new Event('change', { bubbles: true }));
        el.dispatchEvent(new Event('blur', { bubbles: true }));
        highlight(el, false);
      } else {
        setNativeValue(el, value);
      }
      await sleep(1200);
    }
    if (profileJson) {
      await window.__foundHerRunAutofill(profileJson);
    }
  };
})();
