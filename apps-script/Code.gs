/**
 * Weekly Planner AI Alarm - Google Apps Script Backend
 * - Reads Plan, Track, and Invest 500 tabs
 * - Retries & falls back across Gemini models if 503 high demand occurs
 * - Enforces strictly non-overlapping alarm times (no duplicate timestamps)
 */

const CACHE_KEY_DATA = 'AI_SCHEDULE_JSON';
const CACHE_KEY_HASH = 'AI_SCHEDULE_HASH';
const CACHE_KEY_DATE = 'AI_SCHEDULE_DATE';
const GEMINI_MODELS = ['gemini-2.5-flash', 'gemini-2.5-flash-lite', 'gemini-2.0-flash'];

function doGet(e) {
  try {
    const action = (e && e.parameter && e.parameter.action) ? e.parameter.action : 'schedule';
    const forceRefresh = (e && e.parameter && e.parameter.refresh === '1');

    if (action === 'ping') {
      return jsonResponse({ ok: true, message: 'Weekly Planner AI Alarm backend is live.' });
    }

    const schedule = getOrBuildTodaySchedule(forceRefresh);
    return jsonResponse(schedule);
  } catch (err) {
    return jsonResponse({ ok: false, error: err.message || String(err) });
  }
}

function doPost(e) {
  try {
    const body = JSON.parse(e.postData.contents || '{}');
    if (body.action === 'markDone') {
      const result = markHabitInTrackSheet(body.habit, body.done !== false);
      PropertiesService.getScriptProperties().deleteProperty(CACHE_KEY_HASH);
      return jsonResponse(result);
    }
    if (body.action === 'refresh') {
      const schedule = getOrBuildTodaySchedule(true);
      return jsonResponse(schedule);
    }
    return jsonResponse({ ok: false, error: 'Unknown action' });
  } catch (err) {
    return jsonResponse({ ok: false, error: err.message || String(err) });
  }
}

function onSheetEdit(e) {
  PropertiesService.getScriptProperties().deleteProperty(CACHE_KEY_HASH);
}

function getOrBuildTodaySchedule(forceRefresh) {
  const ss = SpreadsheetApp.getActiveSpreadsheet();
  const tz = ss.getSpreadsheetTimeZone() || 'Asia/Kolkata';
  const now = new Date();
  const todayStr = Utilities.formatDate(now, tz, 'yyyy-MM-dd');
  const dayShort = Utilities.formatDate(now, tz, 'EEE');
  const currentTimeStr = Utilities.formatDate(now, tz, 'HH:mm');

  const snapshot = readPlannerSnapshot(ss, dayShort);
  const currentHash = computeHash(JSON.stringify(snapshot) + '|' + todayStr);

  const props = PropertiesService.getScriptProperties();
  const cachedDate = props.getProperty(CACHE_KEY_DATE);
  const cachedHash = props.getProperty(CACHE_KEY_HASH);
  const cachedJson = props.getProperty(CACHE_KEY_DATA);

  if (!forceRefresh && cachedDate === todayStr && cachedHash === currentHash && cachedJson) {
    const parsed = JSON.parse(cachedJson);
    parsed.cached = true;
    return parsed;
  }

  let aiResult;
  try {
    aiResult = callGeminiScheduler(snapshot, todayStr, dayShort, currentTimeStr, tz);
  } catch (err) {
    // Graceful fallback to last cached schedule if Gemini is temporarily overloaded
    if (cachedJson) {
      const fallback = JSON.parse(cachedJson);
      fallback.cached = true;
      fallback.warning = 'Using cached schedule (AI busy): ' + err.message;
      return fallback;
    }
    throw err;
  }

  const cleanedAlarms = enforceNonOverlappingAlarms(aiResult.alarms || []);
  const payload = {
    ok: true,
    date: todayStr,
    day: dayShort,
    generatedAt: Utilities.formatDate(now, tz, 'yyyy-MM-dd HH:mm:ss'),
    priorities: aiResult.priorities || snapshot.todayPriorities,
    investNote: snapshot.investNote,
    summary: aiResult.summary || '',
    alarms: cleanedAlarms,
    cached: false
  };

  props.setProperty(CACHE_KEY_DATE, todayStr);
  props.setProperty(CACHE_KEY_HASH, currentHash);
  props.setProperty(CACHE_KEY_DATA, JSON.stringify(payload));
  return payload;
}

/**
 * Guarantees chronological order and zero colliding alarm times.
 */
function enforceNonOverlappingAlarms(alarms) {
  const toMins = (t) => {
    const m = /^(\d{1,2}):(\d{2})$/.exec((t || '').trim());
    if (!m) return null;
    const h = parseInt(m[1], 10);
    const min = parseInt(m[2], 10);
    if (h < 0 || h > 23 || min < 0 || min > 59) return null;
    return h * 60 + min;
  };
  const toHHMM = (mins) => {
    const clamped = Math.max(0, Math.min(23 * 60 + 59, mins));
    const h = Math.floor(clamped / 60);
    const m = clamped % 60;
    return ('0' + h).slice(-2) + ':' + ('0' + m).slice(-2);
  };

  const valid = alarms
    .map(a => ({ item: a, startMins: toMins(a.time24) }))
    .filter(x => x.startMins !== null)
    .sort((a, b) => a.startMins - b.startMins);

  let lastStart = -10;
  return valid.map(entry => {
    let start = entry.startMins;
    if (start <= lastStart) {
      start = Math.min(23 * 60 + 55, lastStart + 5);
    }
    lastStart = start;
    const copy = Object.assign({}, entry.item);
    copy.time24 = toHHMM(start);
    return copy;
  });
}

function readPlannerSnapshot(ss, dayShort) {
  const planSheet = ss.getSheetByName('Plan');
  const trackSheet = ss.getSheetByName('Track');
  const investSheet = ss.getSheetByName('Invest 500');

  const planValues = planSheet ? planSheet.getDataRange().getDisplayValues() : [];
  const trackValues = trackSheet ? trackSheet.getDataRange().getDisplayValues() : [];
  const investValues = investSheet ? investSheet.getDataRange().getDisplayValues() : [];

  let todayPriorities = [];
  for (let r = 0; r < planValues.length; r++) {
    const row = planValues[r];
    if (row[5] && row[5].trim().toLowerCase() === dayShort.toLowerCase()) {
      todayPriorities = [row[6], row[7], row[8]].filter(x => x && x.trim() !== '');
      break;
    }
  }

  const trackStatus = {};
  if (trackValues.length > 0) {
    let headerRowIdx = -1;
    let dayColIdx = -1;
    for (let r = 0; r < trackValues.length; r++) {
      if (trackValues[r][0] && trackValues[r][0].trim() === 'Habit') {
        headerRowIdx = r;
        for (let c = 0; c < trackValues[r].length; c++) {
          if (trackValues[r][c].trim().toLowerCase() === dayShort.toLowerCase()) {
            dayColIdx = c;
            break;
          }
        }
        break;
      }
    }
    if (headerRowIdx >= 0 && dayColIdx >= 0) {
      for (let r = headerRowIdx + 1; r < trackValues.length; r++) {
        const habitName = (trackValues[r][0] || '').trim();
        if (!habitName || habitName.toUpperCase() === 'TOTAL') break;
        trackStatus[habitName] = (trackValues[r][dayColIdx] || '').trim();
      }
    }
  }

  let investNote = '';
  for (let r = 0; r < investValues.length; r++) {
    const cell = (investValues[r][0] || '').trim();
    if (cell.indexOf('left in') >= 0 || cell.indexOf('Put aside') >= 0) {
      investNote = cell;
      break;
    }
  }

  const planLines = planValues
    .map(row => row.map(c => (c || '').trim()).filter(c => c !== '').join(' | '))
    .filter(line => line !== '');

  return {
    dayShort: dayShort,
    todayPriorities: todayPriorities,
    trackStatus: trackStatus,
    investNote: investNote,
    planText: planLines.join('\n')
  };
}

function callGeminiScheduler(snapshot, todayStr, dayShort, currentTimeStr, tz) {
  const apiKey = PropertiesService.getScriptProperties().getProperty('GEMINI_API_KEY');
  if (!apiKey) {
    throw new Error('Missing GEMINI_API_KEY in Script Properties.');
  }

  const prompt = [
    'You are an intelligent daily schedule & alarm planner for a minimalist Android alarm app.',
    'Today is ' + todayStr + ' (' + dayShort + '), timezone ' + tz + ', current local time ' + currentTimeStr + '.',
    '',
    'USER SHEET DATA (Plan tab):',
    snapshot.planText,
    '',
    'TODAY TRACK STATUS (TRUE = already done, FALSE = pending, - = not scheduled today):',
    JSON.stringify(snapshot.trackStatus),
    '',
    'TODAY TOP PRIORITIES:',
    JSON.stringify(snapshot.todayPriorities),
    '',
    'INVESTMENT GOAL NOTE:',
    snapshot.investNote || 'None',
    '',
    'STRICT SCHEDULING RULES:',
    '1. Build a realistic, NON-OVERLAPPING timed alarm list for TODAY (' + dayShort + ').',
    '2. NEVER put two alarms at the same time24! Every alarm must start AFTER the previous task finishes (at least 5 minutes apart).',
    '3. Do NOT create a separate "Wake up" alarm if Sleep ends at 04:30 — instead make the first morning task start at 04:35 (e.g. 04:35 Oil pulling 20m -> 04:55 Meditation 5m -> 05:00 Bath and brush 30m -> 05:30 Study (deep work) 2h).',
    '4. Strictly respect fixed Start/End times in section 02 and routine notes: Sleep 22:30 (night), Haldi milk 09:00-09:15, Office 10:00-19:30 (with 1h lunch), DevOps class 11:00-12:00 (Mon-Fri), Nap 14:00-14:20, Gym 21:00-22:00 (Mon/Wed/Fri only).',
    '5. Skip any habit whose Track status today is "-" (not scheduled today).',
    '6. Keep reminder messages to 1 crisp sentence referencing "Done means".',
    '7. Set "completed": true if Track status for that habit today is "TRUE", otherwise false.',
    '8. Set "isFixed": true only if the sheet explicitly specifies a fixed clock time, otherwise false.',
    '9. Sort chronologically from 04:30 to 23:30 using 24-hour HH:mm format.',
    '10. Return ONLY valid JSON matching this schema:',
    '{',
    '  "summary": "1-sentence overview of the daily plan",',
    '  "priorities": ["Priority 1", "Priority 2", "Priority 3"],',
    '  "alarms": [',
    '    {',
    '      "id": "unique_slug",',
    '      "title": "Habit or Priority name",',
    '      "time24": "HH:mm",',
    '      "endTime24": "HH:mm",',
    '      "category": "habit|priority|routine|finance",',
    '      "message": "Concise AI reminder message",',
    '      "doneMeans": "What counts as done",',
    '      "completed": false,',
    '      "isFixed": true',
    '    }',
    '  ]',
    '}'
  ].join('\n');

  const payload = {
    contents: [{ parts: [{ text: prompt }] }],
    generationConfig: {
      responseMimeType: 'application/json',
      temperature: 0.15
    }
  };

  let lastError = 'Unknown error';
  for (let m = 0; m < GEMINI_MODELS.length; m++) {
    const model = GEMINI_MODELS[m];
    for (let attempt = 0; attempt < 2; attempt++) {
      const url = 'https://generativelanguage.googleapis.com/v1beta/models/' + model + ':generateContent?key=' + encodeURIComponent(apiKey);
      const resp = UrlFetchApp.fetch(url, {
        method: 'post',
        contentType: 'application/json',
        payload: JSON.stringify(payload),
        muteHttpExceptions: true
      });
      const code = resp.getResponseCode();
      const text = resp.getContentText();
      if (code === 200) {
        const parsedResp = JSON.parse(text);
        const candidateText = parsedResp.candidates &&
          parsedResp.candidates[0] &&
          parsedResp.candidates[0].content &&
          parsedResp.candidates[0].content.parts &&
          parsedResp.candidates[0].content.parts[0] &&
          parsedResp.candidates[0].content.parts[0].text;
        if (candidateText) {
          return JSON.parse(candidateText);
        }
      }
      lastError = model + ' (' + code + '): ' + text;
      if (code === 503 || code === 429) {
        Utilities.sleep(1500);
      } else {
        break;
      }
    }
  }
  throw new Error('AI temporarily busy, please try again in a moment. ' + lastError);
}

function markHabitInTrackSheet(habitTitle, done) {
  const ss = SpreadsheetApp.getActiveSpreadsheet();
  const trackSheet = ss.getSheetByName('Track');
  if (!trackSheet) return { ok: false, error: 'Track sheet not found' };

  const tz = ss.getSpreadsheetTimeZone() || 'Asia/Kolkata';
  const dayShort = Utilities.formatDate(new Date(), tz, 'EEE');
  const data = trackSheet.getDataRange().getDisplayValues();

  let headerRow = -1;
  let dayCol = -1;
  for (let r = 0; r < data.length; r++) {
    if ((data[r][0] || '').trim() === 'Habit') {
      headerRow = r;
      for (let c = 0; c < data[r].length; c++) {
        if ((data[r][c] || '').trim().toLowerCase() === dayShort.toLowerCase()) {
          dayCol = c;
          break;
        }
      }
      break;
    }
  }
  if (headerRow < 0 || dayCol < 0) {
    return { ok: false, error: 'Could not locate Habit/Day column in Track sheet' };
  }

  const target = (habitTitle || '').trim().toLowerCase();
  for (let r = headerRow + 1; r < data.length; r++) {
    const cellName = (data[r][0] || '').trim().toLowerCase();
    if (!cellName || cellName === 'total') break;
    if (cellName === target || target.indexOf(cellName) >= 0 || cellName.indexOf(target) >= 0) {
      const currentVal = (data[r][dayCol] || '').trim();
      if (currentVal === '-') {
        return { ok: true, skipped: true, message: 'Habit not scheduled today' };
      }
      trackSheet.getRange(r + 1, dayCol + 1).setValue(done === true);
      return { ok: true, habit: data[r][0], day: dayShort, done: done === true };
    }
  }
  return { ok: false, error: 'Habit not found in Track sheet: ' + habitTitle };
}

function computeHash(str) {
  const raw = Utilities.computeDigest(Utilities.DigestAlgorithm.MD5, str);
  return raw.map(b => ('0' + (b & 0xFF).toString(16)).slice(-2)).join('');
}

function jsonResponse(obj) {
  return ContentService
    .createTextOutput(JSON.stringify(obj))
    .setMimeType(ContentService.MimeType.JSON);
}
