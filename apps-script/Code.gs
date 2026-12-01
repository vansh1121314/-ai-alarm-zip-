/**
 * Weekly Planner AI Alarm - Google Apps Script Backend
 * Reads Plan, Track, and Invest 500 tabs, uses Gemini AI to build today's
 * timed alarm schedule, auto-refreshes when you edit the sheet, and syncs
 * completed habits back to the Track tab.
 */

const CACHE_KEY_DATA = 'AI_SCHEDULE_JSON';
const CACHE_KEY_HASH = 'AI_SCHEDULE_HASH';
const CACHE_KEY_DATE = 'AI_SCHEDULE_DATE';
const GEMINI_MODEL = 'gemini-2.5-flash';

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

  const aiResult = callGeminiScheduler(snapshot, todayStr, dayShort, currentTimeStr, tz);
  const payload = {
    ok: true,
    date: todayStr,
    day: dayShort,
    generatedAt: Utilities.formatDate(now, tz, 'yyyy-MM-dd HH:mm:ss'),
    priorities: aiResult.priorities || snapshot.todayPriorities,
    investNote: snapshot.investNote,
    summary: aiResult.summary || '',
    alarms: aiResult.alarms || [],
    cached: false
  };

  props.setProperty(CACHE_KEY_DATE, todayStr);
  props.setProperty(CACHE_KEY_HASH, currentHash);
  props.setProperty(CACHE_KEY_DATA, JSON.stringify(payload));
  return payload;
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
    'INSTRUCTIONS:',
    '1. Build a complete, non-overlapping timed alarm list for TODAY (' + dayShort + ') covering all applicable habits, routine blocks (office, gym if scheduled today, priorities), and a brief daily investment reminder if applicable.',
    '2. Strictly respect any fixed Start/End times in section 02 (Habit breakdown) and routine notes (e.g. Sleep 22:30-04:30, Haldi milk 09:00-09:15, DevOps class 11:00-12:00, Nap 14:00-14:20, Office 10:00-19:30 with 1h lunch, Gym Mon/Wed/Fri 21:00-22:00).',
    '3. For habits that apply today (Daily, or matching ' + dayShort + ', and not "-" in Track) that do NOT have a fixed Start time, intelligently slot them into realistic free windows.',
    '4. For each alarm, write a concise, practical reminder message (1 short sentence) referencing its "Done means" target.',
    '5. Set "completed": true if Track status for that habit today is "TRUE", otherwise false.',
    '6. Set "isFixed": true if the sheet explicitly specifies a fixed clock time, otherwise false (AI-slotted).',
    '7. Sort alarms chronologically from 04:30 to 23:59.',
    '8. Return ONLY valid JSON matching this exact schema:',
    '{',
    '  "summary": "1-sentence overview of today's plan",',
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

  const url = 'https://generativelanguage.googleapis.com/v1beta/models/' + GEMINI_MODEL + ':generateContent?key=' + encodeURIComponent(apiKey);
  const payload = {
    contents: [{ parts: [{ text: prompt }] }],
    generationConfig: {
      responseMimeType: 'application/json',
      temperature: 0.2
    }
  };

  const resp = UrlFetchApp.fetch(url, {
    method: 'post',
    contentType: 'application/json',
    payload: JSON.stringify(payload),
    muteHttpExceptions: true
  });

  const code = resp.getResponseCode();
  const text = resp.getContentText();
  if (code !== 200) {
    throw new Error('Gemini API error (' + code + '): ' + text);
  }

  const parsedResp = JSON.parse(text);
  const candidateText = parsedResp.candidates &&
    parsedResp.candidates[0] &&
    parsedResp.candidates[0].content &&
    parsedResp.candidates[0].content.parts &&
    parsedResp.candidates[0].content.parts[0] &&
    parsedResp.candidates[0].content.parts[0].text;

  if (!candidateText) {
    throw new Error('Empty response from Gemini API.');
  }

  return JSON.parse(candidateText);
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
