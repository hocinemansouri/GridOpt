package com.example.server

internal object HostPortalHtml {
    /** [lockedOutSeconds] > 0 shows the wrong-PIN lockout message instead of the incorrect-PIN one. */
    fun renderPinPromptHtml(wrongPin: Boolean, lockedOutSeconds: Long = 0L): String = """
        <!doctype html>
        <html lang="en">
        <head>
          <meta charset="utf-8" />
          <meta name="viewport" content="width=device-width,initial-scale=1" />
          <title>OptiGrade Host • PIN Unlock</title>
          <style>
            body{margin:0;font-family:system-ui,-apple-system,sans-serif;background:#0b1120;color:#f1f5f9;display:grid;place-items:center;min-height:100vh}
            .card{background:#131c2e;border:1px solid #334155;border-radius:16px;padding:28px;max-width:360px;width:90%;box-shadow:0 20px 50px rgba(0,0,0,.4)}
            h1{margin:0 0 8px;font-size:22px}
            p{margin:0 0 18px;color:#94a3b8;font-size:14px}
            input{width:100%;box-sizing:border-box;padding:12px 14px;border-radius:10px;border:1px solid #334155;background:#0b1120;color:#f8fafc;font-size:18px;letter-spacing:4px;text-align:center}
            button{margin-top:14px;width:100%;padding:12px;border:0;border-radius:10px;background:#0d9488;color:#fff;font-weight:600;font-size:15px;cursor:pointer}
            .err{color:#fb7185;font-size:13px;margin-top:10px}
          </style>
        </head>
        <body>
          <form class="card" method="get" action="/">
            <h1>OptiGrade Local Host</h1>
            <p>Enter the host PIN shown on your mobile device to access exam builder, templates, and results.</p>
            <input name="pin" type="password" inputmode="numeric" placeholder="PIN" autofocus required />
            <button type="submit">Unlock Portal</button>
            ${when {
                lockedOutSeconds > 0L ->
                    """<div class="err">Too many wrong PINs. Try again in $lockedOutSeconds seconds.</div>"""
                wrongPin -> """<div class="err">Incorrect PIN. Check the OptiGrade Host screen.</div>"""
                else -> ""
            }}
          </form>
        </body>
        </html>
    """.trimIndent()

    val PORTAL_HTML = """
<!doctype html>
<html lang="en">
<head>
  <meta charset="utf-8" />
  <meta name="viewport" content="width=device-width,initial-scale=1" />
  <title>OptiGrade • Computer Exam Studio</title>
  <style>
    :root{
      --bg:#f8fafc;--card:#ffffff;--ink:#0f172a;--muted:#475569;--teal:#0d9488;--teal-soft:#ccfbf1;
      --border:#cbd5e1;--surface:#f1f5f9;--emerald:#059669;--amber:#d97706;--rose:#e11d48;--header:#0f172a
    }
    body.dark{
      --bg:#0b1120;--card:#111827;--ink:#f1f5f9;--muted:#94a3b8;--teal:#14b8a6;--teal-soft:#134e4a;
      --border:#334155;--surface:#1e293b;--header:#020617
    }
    *{box-sizing:border-box}
    body{margin:0;background:var(--bg);color:var(--ink);font-family:system-ui,-apple-system,Segoe UI,Roboto,sans-serif;line-height:1.45}
    header{background:var(--header);color:#fff;padding:14px 22px;display:flex;flex-wrap:wrap;gap:12px;align-items:center;justify-content:space-between;position:sticky;top:0;z-index:30;border-bottom:1px solid #1e293b}
    .brand{display:flex;align-items:center;gap:10px;flex-wrap:wrap}
    .badge{background:#115e59;color:#99f6e4;padding:4px 10px;border-radius:999px;font-size:12px;font-weight:600}
    .note-pill{background:#1e293b;color:#cbd5e1;padding:4px 10px;border-radius:999px;font-size:12px}
    main{max-width:1240px;margin:18px auto;padding:0 16px 48px;display:grid;gap:16px}
    .tabs{display:flex;gap:8px;flex-wrap:wrap;background:var(--card);border:1px solid var(--border);border-radius:14px;padding:8px}
    .tab{padding:9px 15px;border-radius:10px;border:1px solid transparent;background:transparent;color:var(--muted);font-weight:600;cursor:pointer}
    .tab.active{background:var(--teal);color:#fff}
    .toolbar{display:flex;flex-wrap:wrap;gap:10px;align-items:center;justify-content:space-between}
    select,input,textarea,button{font:inherit;border-radius:10px}
    select,input,textarea{padding:9px 11px;border:1px solid var(--border);background:var(--card);color:var(--ink);width:100%}
    textarea{resize:vertical;min-height:74px}
    .inline-select{width:auto;min-width:210px}
    .btn{padding:8px 13px;border:1px solid var(--border);background:var(--card);color:var(--ink);font-weight:600;cursor:pointer;text-decoration:none;display:inline-flex;align-items:center;justify-content:center;gap:6px;white-space:nowrap}
    .btn-sm{padding:6px 10px;font-size:13px}
    .btn-primary{background:var(--teal);border-color:var(--teal);color:#fff}
    .btn-danger{background:var(--rose);border-color:var(--rose);color:#fff}
    .btn-soft{background:var(--surface);border-color:var(--border)}
    .btn:hover{filter:brightness(.96)}
    .btn:disabled{opacity:.45;cursor:not-allowed}
    .card{background:var(--card);border:1px solid var(--border);border-radius:16px;padding:16px}
    .subcard{background:var(--surface);border:1px solid var(--border);border-radius:14px;padding:14px}
    .grid-kpis{display:grid;grid-template-columns:repeat(auto-fit,minmax(160px,1fr));gap:12px}
    .grid-2{display:grid;grid-template-columns:repeat(auto-fit,minmax(260px,1fr));gap:12px}
    .grid-3{display:grid;grid-template-columns:repeat(auto-fit,minmax(180px,1fr));gap:10px}
    .grid-4{display:grid;grid-template-columns:repeat(auto-fit,minmax(140px,1fr));gap:10px}
    .kpi-lbl{color:var(--muted);font-size:12px;font-weight:700;text-transform:uppercase}
    .kpi-val{font-size:25px;font-weight:700;color:var(--teal);margin-top:4px;font-family:ui-monospace,monospace}
    label.field{display:grid;gap:5px;font-size:13px;font-weight:600;color:var(--muted)}
    .row-wrap{display:flex;flex-wrap:wrap;gap:8px;align-items:center}
    .between{display:flex;flex-wrap:wrap;gap:10px;align-items:center;justify-content:space-between}
    .q-pills{display:flex;flex-wrap:wrap;gap:6px;max-height:130px;overflow:auto;padding:4px 0}
    .q-pill{min-width:38px;height:36px;padding:0 8px;border-radius:10px;border:1px solid var(--border);background:var(--card);color:var(--ink);font-weight:700;font-size:13px;cursor:pointer}
    .q-pill.active{background:var(--teal);border-color:var(--teal);color:#fff}
    .q-pill.has-text{box-shadow:inset 0 -3px 0 var(--emerald)}
    .bubble-btn{width:40px;height:40px;border-radius:999px;border:2px solid var(--border);background:var(--card);color:var(--ink);font-weight:700;cursor:pointer;flex:0 0 auto}
    .bubble-btn.sel{background:var(--teal);border-color:var(--teal);color:#fff}
    .opt-row{display:flex;align-items:center;gap:10px;margin-top:8px}
    .quick-grid{display:grid;grid-template-columns:repeat(auto-fill,minmax(250px,1fr));gap:10px}
    .a4-paper{background:#fff;color:#0f172a;border:2px solid #94a3b8;border-radius:12px;padding:14px;display:grid;gap:10px}
    .zone-grid{display:grid;grid-template-columns:repeat(3,1fr);gap:6px}
    .zone-box{min-height:54px;border:1.5px dashed #94a3b8;border-radius:8px;padding:6px;cursor:pointer;display:flex;flex-direction:column;gap:4px;align-items:center;justify-content:center;background:#f8fafc}
    .zone-box.has-items{border-style:solid;border-color:#0d9488;background:#f0fdfa}
    .zone-chip{padding:3px 7px;border-radius:999px;font-size:11px;font-weight:700;background:#0d9488;color:#fff;cursor:pointer}
    .zone-chip.selected{outline:3px solid #f59e0b}
    .palette-chip{padding:6px 10px;border-radius:999px;border:1px solid var(--border);background:var(--card);color:var(--ink);font-size:12px;font-weight:600;cursor:pointer}
    .palette-chip.active{background:var(--teal);border-color:var(--teal);color:#fff}
    .omr-preview{border:1.5px dashed #0d9488;background:#f0fdfa;color:#0f172a;border-radius:8px;padding:8px 10px;font-size:12px;font-weight:700;display:inline-flex;align-items:center;gap:6px}
    table{width:100%;border-collapse:collapse;font-size:14px}
    th,td{text-align:start;padding:9px 8px;border-bottom:1px solid var(--border)}
    th{color:var(--muted);font-size:12px;text-transform:uppercase}
    .pill{padding:3px 8px;border-radius:8px;font-weight:700;font-size:12px;font-family:ui-monospace,monospace}
    .bars{display:grid;grid-template-columns:repeat(5,1fr);gap:10px;align-items:end;height:130px;padding-top:18px}
    .bar-col{display:flex;flex-direction:column;align-items:center;height:100%;justify-content:flex-end;gap:4px}
    .bar{width:64%;background:var(--teal);border-radius:8px 8px 0 0;min-height:4px;transition:height .2s}
    .toast{position:fixed;bottom:18px;right:18px;background:#0f172a;color:#fff;padding:11px 16px;border-radius:12px;box-shadow:0 12px 30px rgba(0,0,0,.3);z-index:80;display:none;font-weight:600;max-width:420px}
    .modal-bg{position:fixed;inset:0;background:rgba(15,23,42,.6);display:none;place-items:center;padding:16px;z-index:60}
    .modal{background:var(--card);color:var(--ink);border:1px solid var(--border);border-radius:16px;max-width:760px;width:100%;padding:20px;display:grid;gap:12px}
    .hidden{display:none!important}
  </style>
</head>
<body>
  <header>
    <div class="brand">
      <strong style="font-size:20px">OptiGrade</strong>
      <span class="badge" id="tBadge">Computer Exam Studio</span>
      <span class="note-pill" id="tScanNote">Paper scanning stays on mobile</span>
    </div>
    <div class="row-wrap">
      <button class="btn btn-sm" onclick="toggleTheme()" id="themeBtn">Dark Mode</button>
      <button class="btn btn-sm" onclick="toggleLang()" id="langBtn">العربية</button>
      <button class="btn btn-sm" onclick="refreshAll()" id="tRefresh">Refresh</button>
      <button class="btn btn-primary btn-sm" onclick="startNewDraft()" id="tNewExam">+ New Exam</button>
    </div>
  </header>

  <main>
    <div class="card toolbar">
      <div class="row-wrap" style="flex:1">
        <label for="quizSelect" style="font-weight:700" id="tActiveQuiz">Active Exam:</label>
        <select id="quizSelect" class="inline-select" onchange="onQuizSelected()"></select>
        <span id="quizMeta" style="color:var(--muted);font-size:13px"></span>
        <span id="dirtyBadge" class="pill hidden" style="background:#fef3c7;color:#92400e">Unsaved changes</span>
      </div>
      <div class="row-wrap">
        <button class="btn btn-sm" onclick="duplicateCurrentDraft()" id="tDupBtn">Duplicate</button>
        <button class="btn btn-danger btn-sm" onclick="deleteCurrentQuiz()" id="tDelBtn">Delete</button>
        <button class="btn btn-primary btn-sm" onclick="saveCurrentExam()" id="tSaveTop">Save Exam to Phone</button>
      </div>
    </div>

    <div class="tabs">
      <button class="tab active" data-tab="builder" onclick="switchTab('builder')" id="tabBuilder">1. Exam & Questions Builder</button>
      <button class="tab" data-tab="layout" onclick="switchTab('layout')" id="tabLayout">2. A4 Template & Exports</button>
      <button class="tab" data-tab="analytics" onclick="switchTab('analytics')" id="tabAnalytics">3. Results & Analytics</button>
      <button class="tab" data-tab="settings" onclick="switchTab('settings')" id="tabSettings">4. Settings & Custom Types</button>
    </div>

    <!-- TAB 1: EXAM & QUESTIONS BUILDER -->
    <section id="pane-builder" style="display:grid;gap:14px">
      <div class="card" style="display:grid;gap:12px">
        <div class="between">
          <strong id="tExamInfoHeading" style="font-size:16px">Exam Details & Grading Rules</strong>
          <span id="draftModeBadge" class="pill" style="background:var(--teal-soft);color:var(--teal)">Editing</span>
        </div>
        <div class="grid-3">
          <label class="field"><span id="lblTitle">Exam Title *</span><input id="bTitle" oninput="onMetaInput()" placeholder="e.g. Biology Midterm" /></label>
          <label class="field"><span id="lblSubject">Subject</span><input id="bSubject" oninput="onMetaInput()" placeholder="e.g. Biology" /></label>
          <label class="field"><span id="lblCurriculum">Curriculum / Track</span><input id="bCurriculum" oninput="onMetaInput()" placeholder="e.g. Cambridge IGCSE / Ministry" /></label>
          <label class="field"><span id="lblSchool">School / Institution</span><input id="bSchool" oninput="onMetaInput()" placeholder="e.g. Al-Noor Academy" /></label>
          <label class="field"><span id="lblTime">Exam Duration / Time</span><input id="bTime" oninput="onMetaInput()" placeholder="e.g. 1 hour / ساعة واحدة" /></label>
          <label class="field"><span id="lblCode">Template Code</span><input id="bCode" oninput="onMetaInput()" placeholder="QG-1001" /></label>
          <label class="field"><span id="lblPts">Pts / Question</span><input id="bPts" type="number" step="0.25" min="0.25" max="100" oninput="onMetaInput()" /></label>
        </div>
        <div class="grid-4">
          <label class="field"><span id="lblQCount">Questions (1-60)</span><input id="bQCount" type="number" min="1" max="60" onchange="onQuestionCountChanged()" /></label>
          <label class="field"><span id="lblChoices">Single-Choice Options</span>
            <select id="bChoices" onchange="onChoicesChanged()">
              <option value="3">3 (A-C)</option>
              <option value="4">4 (A-D)</option>
              <option value="5">5 (A-E)</option>
            </select>
          </label>
          <label class="field"><span id="lblOmrCols">OMR Sheet Columns</span>
            <select id="bCols" onchange="onMetaInput()">
              <option value="1">1 Col</option>
              <option value="2">2 Cols</option>
              <option value="3">3 Cols</option>
            </select>
          </label>
          <label class="field"><span id="lblScoring">Multi-Answer Rule</span>
            <select id="bScoring" onchange="onMetaInput()">
              <option value="ALL_OR_NOTHING">Exact Match</option>
              <option value="PARTIAL_CREDIT">Partial Credit</option>
              <option value="PENALTY_WRONG">Negative Penalty</option>
            </select>
          </label>
        </div>
      </div>

      <!-- AI Excel/CSV Bar -->
      <div class="subcard between">
        <div style="display:grid;gap:4px">
          <strong id="tAiBarTitle">AI Excel / CSV Workflow</strong>
          <span id="tAiBarSub" style="font-size:12px;color:var(--muted)">Export template or copy AI prompt, then import the AI-filled .xlsx or .csv file to update all questions.</span>
        </div>
        <div class="row-wrap">
          <button class="btn btn-sm" onclick="downloadQuizResource('template.xlsx')" id="tExpXlsx">Export .xlsx</button>
          <button class="btn btn-sm" onclick="downloadQuizResource('template.csv')" id="tExpCsv">Export .csv</button>
          <button class="btn btn-sm" onclick="copyAiPrompt()" id="tCopyAi">Copy AI Prompt + Table</button>
          <label class="btn btn-primary btn-sm" style="cursor:pointer" id="tImpExcel">Import .xlsx / .csv
            <input type="file" accept=".xlsx,.csv,.txt" style="display:none" onchange="importSpreadsheetFile(this)" />
          </label>
        </div>
      </div>

      <!-- Questions Editor Card -->
      <div class="card" style="display:grid;gap:12px">
        <div class="between">
          <div>
            <strong id="tQHeading" style="font-size:16px">Questions & Answer Key</strong>
            <div id="tQSub" style="font-size:12px;color:var(--muted)">Write each question, options, and tap bubbles to set correct answers.</div>
          </div>
          <div class="row-wrap">
            <button class="btn btn-sm" id="modeStepperBtn" onclick="setEditorMode('stepper')">Write 1-by-1</button>
            <button class="btn btn-sm" id="modeGridBtn" onclick="setEditorMode('grid')">Quick Key Grid</button>
          </div>
        </div>

        <!-- Set All Questions Type -->
        <div class="subcard row-wrap">
          <span style="font-size:13px;font-weight:700;color:var(--muted)" id="tSetAllLbl">Set All Questions Type:</span>
          <select id="bulkTypeSelect" class="inline-select" style="min-width:190px"></select>
          <button class="btn btn-sm" onclick="applyBulkQuestionType()" id="tApplyAllBtn">Apply to All</button>
        </div>

        <!-- Stepper Mode -->
        <div id="stepperPane" style="display:grid;gap:12px">
          <div class="q-pills" id="questionPills"></div>
          <div class="subcard" id="activeQuestionCard" style="display:grid;gap:10px"></div>
          <div class="between">
            <button class="btn btn-sm" onclick="stepQuestion(-1)" id="tPrevQ">Previous</button>
            <div class="row-wrap">
              <button class="btn btn-sm" onclick="addQuestionToDraft()" id="tAddQ">+ Question</button>
              <button class="btn btn-sm" onclick="stepQuestion(1)" id="tNextQ">Next</button>
            </div>
          </div>
        </div>

        <!-- Quick Grid Mode -->
        <div id="gridPane" class="quick-grid hidden"></div>

        <div class="between" style="padding-top:4px;border-top:1px solid var(--border)">
          <span id="writtenSummary" style="font-size:13px;color:var(--muted)"></span>
          <div class="row-wrap">
            <button class="btn" onclick="saveCurrentExam()" id="tSaveExamBtn">Save Exam to Phone</button>
            <button class="btn btn-primary" onclick="saveAndOpenA4()" id="tSaveAndA4Btn">Save & Export A4 PDF</button>
          </div>
        </div>
      </div>
    </section>

    <!-- TAB 2: A4 TEMPLATE LAYOUT & EXPORTS -->
    <section id="pane-layout" class="hidden" style="display:grid;gap:14px">
      <div class="card" style="display:grid;gap:12px">
        <div class="between">
          <div>
            <strong id="tLayoutHeading" style="font-size:16px">A4 Exam Template Layout & OMR Box</strong>
            <div id="tLayoutSub" style="font-size:12px;color:var(--muted)">Set page count, columns, compact 8-9 cm OMR box placement, and header/footer labels.</div>
          </div>
          <div class="row-wrap">
            <button class="btn btn-sm" onclick="applyLabelPreset(false)" id="tLtrPreset">LTR Default</button>
            <button class="btn btn-sm" onclick="applyLabelPreset(true)" id="tRtlPreset">RTL Arabic</button>
            <button class="btn btn-sm" onclick="saveAsLayoutTemplatePrompt()" id="btnSaveLayoutTpl">+ Save as Template</button>
            <button class="btn btn-sm" onclick="applyCurrentLayoutToAllExams()" id="btnApplyLayoutAll">Apply to All Exams</button>
            <label style="display:inline-flex;align-items:center;gap:6px;cursor:pointer;font-size:12px;font-weight:600">
              <input type="checkbox" id="chkSaveLayoutDefault" checked style="width:auto" />
              <span id="lblSaveLayoutDefault">Save as default for upcoming exams</span>
            </label>
            <button class="btn btn-primary btn-sm" onclick="saveLayoutAndDefault()" id="tSaveLayoutBtn">Save Layout</button>
          </div>
        </div>

        <div class="subcard" id="savedLayoutTemplatesBar" style="display:grid;gap:8px">
          <div class="between">
            <span style="font-size:12px;font-weight:700;color:var(--muted)" id="tSavedTplLbl">Saved Reusable Layout Templates</span>
            <button type="button" class="btn btn-sm hidden" id="btnResetDefaultLayout" onclick="clearDefaultLayout()">Reset Default</button>
          </div>
          <div class="row-wrap" id="savedLayoutTemplatesRow"></div>
        </div>

        <div class="grid-4">
          <label class="field"><span id="lblExamPages">Exam Pages</span>
            <select id="lPages" onchange="onLayoutChanged()">
              <option value="0">Auto</option>
              <option value="1">1</option><option value="2">2</option><option value="3">3</option>
              <option value="4">4</option><option value="5">5</option><option value="6">6</option>
              <option value="8">8</option><option value="10">10</option><option value="12">12</option>
            </select>
          </label>
          <label class="field"><span id="lblExamCols">Exam Columns</span>
            <select id="lCols" onchange="onLayoutChanged()">
              <option value="1">1 Col</option>
              <option value="2">2 Cols</option>
              <option value="3">3 Cols</option>
            </select>
          </label>
          <label class="field"><span id="lblOmrW">OMR Box Width (8-9.5 cm)</span>
            <select id="lOmrWidth" onchange="onLayoutChanged()">
              <option value="8.0">8.0 cm</option>
              <option value="8.5">8.5 cm</option>
              <option value="9.0">9.0 cm</option>
              <option value="9.5">9.5 cm</option>
            </select>
          </label>
          <label class="field"><span id="lblOmrPos">OMR Box on Page 1</span>
            <select id="lOmrPos" onchange="onLayoutChanged()">
              <option value="TOP_RIGHT">Top Right</option>
              <option value="TOP_LEFT">Top Left</option>
              <option value="BOTTOM_RIGHT">Bottom Right</option>
              <option value="BOTTOM_LEFT">Bottom Left</option>
              <option value="OFF">Off</option>
            </select>
          </label>
        </div>

        <div class="subcard" style="display:grid;gap:10px">
          <div class="between">
            <div>
              <strong style="font-size:14px" id="tOmrFieldsTitle">Customize OMR Fields & Labels</strong>
              <div id="tOmrFieldsSub" style="font-size:12px;color:var(--muted)">Show or hide school name, subject, duration, student fields, headers, or bubble letters inside the OMR box.</div>
            </div>
            <div class="row-wrap">
              <button type="button" class="btn btn-sm" onclick="applyOmrPreset(true)" id="btnOmrAll">Show All</button>
              <button type="button" class="btn btn-sm" onclick="applyOmrPreset(false)" id="btnOmrMin">Minimal (Grid Only)</button>
            </div>
          </div>
          <div class="row-wrap" style="gap:10px 14px">
            <label style="display:inline-flex;align-items:center;gap:6px;cursor:pointer;font-size:13px"><input type="checkbox" id="omrShowSchool" onchange="onOmrFieldChanged()" style="width:auto" /><span id="lblOmrSchool">School Name</span></label>
            <label style="display:inline-flex;align-items:center;gap:6px;cursor:pointer;font-size:13px"><input type="checkbox" id="omrShowTitle" onchange="onOmrFieldChanged()" style="width:auto" /><span id="lblOmrTitle">Exam Title</span></label>
            <label style="display:inline-flex;align-items:center;gap:6px;cursor:pointer;font-size:13px"><input type="checkbox" id="omrShowCode" onchange="onOmrFieldChanged()" style="width:auto" /><span id="lblOmrCode">Template Code</span></label>
            <label style="display:inline-flex;align-items:center;gap:6px;cursor:pointer;font-size:13px"><input type="checkbox" id="omrShowSubject" onchange="onOmrFieldChanged()" style="width:auto" /><span id="lblOmrSubject">Subject</span></label>
            <label style="display:inline-flex;align-items:center;gap:6px;cursor:pointer;font-size:13px"><input type="checkbox" id="omrShowCurriculum" onchange="onOmrFieldChanged()" style="width:auto" /><span id="lblOmrCurriculum">Curriculum</span></label>
            <label style="display:inline-flex;align-items:center;gap:6px;cursor:pointer;font-size:13px"><input type="checkbox" id="omrShowTime" onchange="onOmrFieldChanged()" style="width:auto" /><span id="lblOmrTime">Duration</span></label>
            <label style="display:inline-flex;align-items:center;gap:6px;cursor:pointer;font-size:13px"><input type="checkbox" id="omrShowSummary" onchange="onOmrFieldChanged()" style="width:auto" /><span id="lblOmrSummary">Q Count & Options</span></label>
            <label style="display:inline-flex;align-items:center;gap:6px;cursor:pointer;font-size:13px"><input type="checkbox" id="omrShowStudentName" onchange="onOmrFieldChanged()" style="width:auto" /><span id="lblOmrStuName">Student Name Line</span></label>
            <label style="display:inline-flex;align-items:center;gap:6px;cursor:pointer;font-size:13px"><input type="checkbox" id="omrShowStudentId" onchange="onOmrFieldChanged()" style="width:auto" /><span id="lblOmrStuId">Student ID Line</span></label>
            <label style="display:inline-flex;align-items:center;gap:6px;cursor:pointer;font-size:13px"><input type="checkbox" id="omrShowScoreBox" onchange="onOmrFieldChanged()" style="width:auto" /><span id="lblOmrScore">Score Box</span></label>
            <label style="display:inline-flex;align-items:center;gap:6px;cursor:pointer;font-size:13px"><input type="checkbox" id="omrShowColHeaders" onchange="onOmrFieldChanged()" style="width:auto" /><span id="lblOmrColHdr">Column Headers</span></label>
            <label style="display:inline-flex;align-items:center;gap:6px;cursor:pointer;font-size:13px"><input type="checkbox" id="omrShowQNums" onchange="onOmrFieldChanged()" style="width:auto" /><span id="lblOmrQNums">Question Numbers</span></label>
            <label style="display:inline-flex;align-items:center;gap:6px;cursor:pointer;font-size:13px"><input type="checkbox" id="omrShowBubbleLetters" onchange="onOmrFieldChanged()" style="width:auto" /><span id="lblOmrLetters">Bubble Letters</span></label>
          </div>
          <div class="grid-4">
            <label class="field"><span id="lblOmrCustomTitle">Custom OMR Title</span><input id="omrCustomTitle" maxlength="40" oninput="onOmrFieldChanged()" placeholder="Optional override" /></label>
            <label class="field"><span id="lblOmrCustomName">Name Label</span><input id="omrCustomName" maxlength="24" oninput="onOmrFieldChanged()" placeholder="Name / الاسم" /></label>
            <label class="field"><span id="lblOmrCustomId">ID Label</span><input id="omrCustomId" maxlength="24" oninput="onOmrFieldChanged()" placeholder="ID / الرقم" /></label>
            <label class="field"><span id="lblOmrCustomScore">Score Label</span><input id="omrCustomScore" maxlength="24" oninput="onOmrFieldChanged()" placeholder="Score / الدرجة" /></label>
          </div>
        </div>

        <div class="subcard" style="display:grid;gap:10px">
          <div class="between">
            <span style="font-size:13px;font-weight:700" id="tLabelHint">1) Click a label below  •  2) Click any dashed box on the A4 layout to move it</span>
            <button class="btn btn-sm" onclick="hideSelectedLabel()" id="tHideLblBtn">Hide Selected</button>
          </div>
          <div class="row-wrap" id="labelPalette"></div>
          <div class="a4-paper">
            <div style="font-size:11px;font-weight:700;color:#64748b" id="tHdrArea">HEADER AREA</div>
            <div class="zone-grid" id="headerZoneGrid"></div>
            <div style="border-top:1px solid #cbd5e1;padding-top:8px;display:grid;gap:6px">
              <div class="between">
                <span style="font-size:11px;font-weight:700;color:#64748b" id="tBodyArea">QUESTIONS AREA</span>
                <span id="a4OmrBadge" class="omr-preview">OMR 8.5cm • Top Right</span>
              </div>
              <div id="a4ColsPreview" style="display:grid;gap:8px;grid-template-columns:1fr"></div>
            </div>
            <div style="font-size:11px;font-weight:700;color:#64748b" id="tFtrArea">FOOTER AREA</div>
            <div class="zone-grid" id="footerZoneGrid"></div>
          </div>
        </div>
      </div>

      <div class="card" style="display:grid;gap:10px">
        <strong id="tExportHeading" style="font-size:16px">Export Exam & Templates</strong>
        <div class="row-wrap">
          <label style="display:inline-flex;align-items:center;gap:6px;cursor:pointer;font-weight:600">
            <input type="checkbox" id="chkIncOmr" checked style="width:auto" />
            <span id="lblIncOmr">Include OMR Box (Page 1)</span>
          </label>
          <label style="display:inline-flex;align-items:center;gap:6px;cursor:pointer;font-weight:600;margin-inline-start:12px">
            <input type="checkbox" id="chkIncKey" style="width:auto" />
            <span id="lblIncKey">Include Teacher Key</span>
          </label>
        </div>
        <div class="row-wrap">
          <button class="btn btn-primary" onclick="downloadA4Pdf()" id="btnDlA4">Download A4 Exam PDF</button>
          <button class="btn" onclick="downloadWordDocx()" id="btnDlDocx">Word Exam (.docx)</button>
          <button class="btn" onclick="downloadQuizResource('template.png')" id="btnDlPng">OMR PNG Sheet</button>
          <button class="btn" onclick="downloadQuizResource('template.pdf')" id="btnDlOmrPdf">OMR PDF Strips</button>
          <button class="btn" onclick="downloadQuizResource('template.xlsx')" id="btnDlXlsx">Excel (.xlsx)</button>
          <button class="btn" onclick="downloadQuizResource('template.csv')" id="btnDlCsv">CSV (.csv)</button>
        </div>
      </div>
    </section>

    <!-- TAB 3: RESULTS & ANALYTICS -->
    <section id="pane-analytics" class="hidden" style="display:grid;gap:14px">
      <div class="between card">
        <strong id="tAnalyticsTop">Performance Analytics & Student Sheets</strong>
        <div class="row-wrap">
          <button class="btn btn-primary btn-sm" onclick="downloadQuizResource('analytics.pdf')" id="btnDlAnaPdf">Analytics PDF</button>
          <button class="btn btn-sm" onclick="downloadQuizResource('results.csv')" id="btnDlGradesCsv">Export Grades CSV</button>
        </div>
      </div>
      <div class="grid-kpis" id="kpiGrid"></div>
      <div class="grid-2">
        <div class="card">
          <h3 style="margin:0 0 8px" id="tDist">Score Distribution</h3>
          <div class="bars" id="histogram"></div>
        </div>
        <div class="card">
          <h3 style="margin:0 0 8px" id="tItemAna">Item Analysis (Questions)</h3>
          <div style="max-height:240px;overflow:auto">
            <table>
              <thead><tr><th>Q#</th><th id="thType">Type</th><th id="thKey">Key</th><th id="thCor">Correct %</th><th id="thWrong">Top Wrong</th></tr></thead>
              <tbody id="itemTable"></tbody>
            </table>
          </div>
        </div>
      </div>
      <div class="card">
        <h3 style="margin:0 0 10px" id="tResultsTitle">Graded Student Results</h3>
        <div style="overflow:auto">
          <table>
            <thead><tr><th id="thStu">Student</th><th id="thId">ID</th><th id="thScore">Score</th><th>%</th><th id="thBreak">Breakdown</th><th id="thPhoto">Sheet Photo</th></tr></thead>
            <tbody id="resultsTable"></tbody>
          </table>
        </div>
      </div>
    </section>

    <!-- TAB 4: SETTINGS & CUSTOM QUESTION TYPES -->
    <section id="pane-settings" class="hidden" style="display:grid;gap:14px">
      <div class="card" style="display:grid;gap:12px">
        <div class="between">
          <div>
            <strong id="tDefHeading" style="font-size:16px">School, Subject & Exam Defaults</strong>
            <div id="tDefSub" style="font-size:12px;color:var(--muted)">Saved directly on your mobile device and applied automatically to new exams and A4 headers.</div>
          </div>
          <button class="btn btn-primary btn-sm" onclick="saveHostSettings()" id="tSaveSettingsBtn">Save Defaults</button>
        </div>
        <div class="grid-3">
          <label class="field"><span id="sSchoolLbl">School / Institution</span><input id="sSchool" placeholder="e.g. Al-Noor Academy" /></label>
          <label class="field"><span id="sSubjectLbl">Default Subject</span><input id="sSubject" placeholder="e.g. Mathematics" /></label>
          <label class="field"><span id="sCurriculumLbl">Default Curriculum</span><input id="sCurriculum" placeholder="e.g. National Curriculum / IGCSE / IB" /></label>
          <label class="field"><span id="sTimeLbl">Default Exam Time</span>
            <div class="row-wrap">
              <input id="sTime" placeholder="e.g. 1 hour / ساعة واحدة" style="flex:1;min-width:140px" />
              <button type="button" class="btn btn-sm" onclick="addHostTimePreset()" id="sAddTimePresetBtn">+ Add</button>
            </div>
          </label>
          <label class="field"><span id="sScoringLbl">Default Multi-Answer Rule</span>
            <select id="sScoring">
              <option value="ALL_OR_NOTHING">Exact Match</option>
              <option value="PARTIAL_CREDIT">Partial Credit</option>
              <option value="PENALTY_WRONG">Negative Penalty</option>
            </select>
          </label>
          <label class="field"><span id="sPtsLbl">Default Pts / Question</span><input id="sPts" type="number" step="0.25" min="0.25" max="100" /></label>
        </div>
        <div class="subcard" style="display:grid;gap:8px">
          <div class="between">
            <span id="sPresetsHint" style="font-size:12px;color:var(--muted);font-weight:600">Saved duration options (click to select or add custom):</span>
            <button type="button" class="btn btn-sm" onclick="resetHostTimePresets()" id="sResetTimePresetsBtn">Reset</button>
          </div>
          <div id="sTimePresetsRow" class="row-wrap"></div>
        </div>
      </div>

      <div class="card" style="display:grid;gap:12px">
        <div class="between">
          <div>
            <strong id="tCustomHeading" style="font-size:16px">Custom Question Types</strong>
            <div id="tCustomSub" style="font-size:12px;color:var(--muted)">Create reusable 2-6 option types (e.g. 5 options, Likert 1-5) synced with your phone.</div>
          </div>
          <button class="btn btn-primary btn-sm" onclick="openCustomTypeModal(null)" id="tNewCustomBtn">+ Create Custom Type</button>
        </div>
        <div id="customTypesList" class="grid-2"></div>
      </div>
    </section>
  </main>

  <div class="modal-bg" id="photoModal" onclick="this.style.display='none'">
    <div class="modal" onclick="event.stopPropagation()">
      <div class="between">
        <strong id="photoTitle">Student Answer Sheet</strong>
        <button class="btn btn-sm" onclick="document.getElementById('photoModal').style.display='none'">Close</button>
      </div>
      <img id="photoImg" src="" alt="Student Sheet" style="width:100%;max-height:75vh;object-fit:contain;border-radius:10px;background:#0f172a" />
    </div>
  </div>

  <div class="modal-bg" id="customTypeModal">
    <form class="modal" style="max-width:460px" onsubmit="submitCustomType(event)">
      <div class="between">
        <strong id="ctModalTitle">Custom Question Type</strong>
        <button type="button" class="btn btn-sm" onclick="closeCustomTypeModal()">Close</button>
      </div>
      <input type="hidden" id="ctId" />
      <label class="field"><span>Type Name *</span><input id="ctName" required placeholder="e.g. Multi (5) or Scale 1-5" /></label>
      <label class="field"><span>Option Labels (comma-separated, 2-6)</span><input id="ctLabels" required placeholder="A, B, C, D, E" /></label>
      <label class="field"><span>Selection Rule</span>
        <select id="ctAllowMulti">
          <option value="true">Multi-Selection</option>
          <option value="false">Single Answer</option>
        </select>
      </label>
      <div class="row-wrap" style="justify-content:flex-end">
        <button type="button" class="btn" onclick="closeCustomTypeModal()">Cancel</button>
        <button type="submit" class="btn btn-primary">Save Custom Type</button>
      </div>
    </form>
  </div>

  <div class="toast" id="toast"></div>

  <script>
    let quizzes = [];
    let customTypes = [];
    let hostSettings = { schoolName:'', defaultSubject:'', defaultCurriculum:'', examTime:'1 hour', examTimePresets:['1 hour','1.5 hours','2 hours','3 hours'], defaultScoringMode:'PARTIAL_CREDIT', defaultPointsPerQuestion:1.0 };
    let selectedId = null;
    let draft = null;
    let dirty = false;
    let activeTab = 'builder';
    let editorMode = 'stepper';
    let activeQ = 1;
    let selectedLabelId = 'SCHOOL_NAME';
    let lang = 'en';
    let darkMode = false;

    const HEADER_ZONES = [
      'HEADER_TOP_LEFT','HEADER_TOP_CENTER','HEADER_TOP_RIGHT',
      'HEADER_MID_LEFT','HEADER_MID_CENTER','HEADER_MID_RIGHT',
      'HEADER_BOT_LEFT','HEADER_BOT_CENTER','HEADER_BOT_RIGHT'
    ];
    const FOOTER_ZONES = ['FOOTER_LEFT','FOOTER_CENTER','FOOTER_RIGHT'];
    const ALL_LABELS = ['SCHOOL_NAME','EXAM_TITLE','SUBJECT','EXAM_TIME','TEMPLATE_CODE','STUDENT_NAME','STUDENT_ID','SCORE_BOX','PAGE_NUMBER'];

    const I18N = {
      en: {
        dir:'ltr', langBtn:'العربية', darkBtn:'Dark Mode', lightBtn:'Light Mode',
        badge:'Computer Exam Studio', scanNote:'Paper scanning stays on mobile',
        refresh:'Refresh', newExam:'+ New Exam', activeQuiz:'Active Exam:',
        dup:'Duplicate', del:'Delete', saveTop:'Save Exam to Phone',
        tabBuilder:'1. Exam & Questions Builder', tabLayout:'2. A4 Template & Exports',
        tabAnalytics:'3. Results & Analytics', tabSettings:'4. Settings & Custom Types',
        viewPhoto:'View Photo', unsaved:'Unsaved changes',
        editing:'Editing Saved Exam', creating:'New Unsaved Exam',
        promptLbl:'Question Text', promptPh:'Type the question here...',
        optPh:'Option text', textKeyLbl:'Accepted Text Answer(s)', textKeyPh:'e.g. Paris | باريس',
        qOf:'Question ', of:' of ', yes:'Yes', no:'No',
        labels:{
          SCHOOL_NAME:'School', EXAM_TITLE:'Title', SUBJECT:'Subject', EXAM_TIME:'Time',
          TEMPLATE_CODE:'Code', STUDENT_NAME:'Student', STUDENT_ID:'ID', SCORE_BOX:'Score', PAGE_NUMBER:'Page #'
        },
        types:{
          SINGLE_CHOICE:'Single', MULTI_CHOICE_3:'Multi (3)', MULTI_CHOICE:'Multi (4)', YES_NO:'Yes / No', TEXT_ANSWER:'Text'
        },
        omrFields:{
          title:'Customize OMR Fields & Labels',
          sub:'Show or hide school name, subject, duration, student fields, headers, or bubble letters inside the OMR box.',
          all:'Show All', min:'Minimal (Grid Only)',
          school:'School Name', examTitle:'Exam Title', code:'Template Code', subject:'Subject', curriculum:'Curriculum',
          time:'Duration', summary:'Q Count & Options', stuName:'Student Name Line', stuId:'Student ID Line',
          score:'Score Box', colHdr:'Column Headers', qNums:'Question Numbers', letters:'Bubble Letters',
          cTitle:'Custom OMR Title', cName:'Name Label', cId:'ID Label', cScore:'Score Label',
          saveTpl:'+ Save as Template', applyAll:'Apply to All Exams', saveDef:'Save as default for upcoming exams',
          savedTpls:'Saved Reusable Layout Templates', resetDef:'Reset Default', defBadge:'Active Default'
        }
      },
      ar: {
        dir:'rtl', langBtn:'EN', darkBtn:'الوضع الداكن', lightBtn:'الوضع الفاتح',
        badge:'استوديو الاختبارات على الكمبيوتر', scanNote:'مسح الأوراق عبر كاميرا الهاتف فقط',
        refresh:'تحديث', newExam:'+ اختبار جديد', activeQuiz:'الاختبار النشط:',
        dup:'نسخ', del:'حذف', saveTop:'حفظ الاختبار على الهاتف',
        tabBuilder:'1. بناء الاختبار والأسئلة', tabLayout:'2. قالب A4 والتصدير',
        tabAnalytics:'3. النتائج والتحليلات', tabSettings:'4. الإعدادات والأنواع المخصصة',
        viewPhoto:'عرض الورقة', unsaved:'تغييرات غير محفوظة',
        editing:'تعديل اختبار محفوظ', creating:'اختبار جديد غير محفوظ',
        promptLbl:'نص السؤال', promptPh:'اكتب نص السؤال هنا...',
        optPh:'نص الخيار', textKeyLbl:'الإجابة النصية المقبولة', textKeyPh:'مثال: الرياض | Riyadh',
        qOf:'سؤال ', of:' من ', yes:'نعم', no:'لا',
        labels:{
          SCHOOL_NAME:'المدرسة', EXAM_TITLE:'العنوان', SUBJECT:'المادة', EXAM_TIME:'الوقت',
          TEMPLATE_CODE:'الرمز', STUDENT_NAME:'اسم الطالب', STUDENT_ID:'الرقم', SCORE_BOX:'الدرجة', PAGE_NUMBER:'الصفحة'
        },
        types:{
          SINGLE_CHOICE:'اختيار', MULTI_CHOICE_3:'متعدد (3)', MULTI_CHOICE:'متعدد (4)', YES_NO:'نعم/لا', TEXT_ANSWER:'نصي'
        },
        omrFields:{
          title:'تخصيص حقول وتسميات ورقة OMR',
          sub:'أظهر أو أخفِ اسم المدرسة والمادة والوقت وأسطر الطالب والحروف داخل مربع OMR.',
          all:'إظهار الكل', min:'مضغوط (دوائر فقط)',
          school:'اسم المدرسة', examTitle:'عنوان الاختبار', code:'رمز النموذج', subject:'المادة', curriculum:'المنهج الدراسي',
          time:'المدة', summary:'ملخص الأسئلة والخيارات', stuName:'سطر اسم الطالب', stuId:'سطر رقم الطالب',
          score:'خانة الدرجة', colHdr:'رؤوس الأعمدة', qNums:'أرقام الأسئلة', letters:'الحروف داخل الدوائر',
          cTitle:'عنوان بديل لـ OMR', cName:'تسمية الاسم', cId:'تسمية الرقم', cScore:'تسمية الدرجة',
          saveTpl:'+ حفظ كقالب', applyAll:'تطبيق على كل الاختبارات', saveDef:'حفظ كافتراضي للاختبارات القادمة',
          savedTpls:'قوالب التخطيط القابلة لإعادة الاستخدام', resetDef:'إعادة ضبط الافتراضي', defBadge:'افتراضي نشط'
        }
      }
    };

    function t(){ return I18N[lang]; }
    function esc(s){ return String(s == null ? '' : s).replace(/[&<>"]/g, c => ({'&':'&amp;','<':'&lt;','>':'&gt;','"':'&quot;'}[c])); }
    function toast(msg){
      const el = document.getElementById('toast');
      el.textContent = msg;
      el.style.display = 'block';
      clearTimeout(toast._tid);
      toast._tid = setTimeout(() => { el.style.display = 'none'; }, 3400);
    }
    function setDirty(v){
      dirty = v;
      document.getElementById('dirtyBadge').classList.toggle('hidden', !v);
    }
    function toggleTheme(){
      darkMode = !darkMode;
      document.body.classList.toggle('dark', darkMode);
      document.getElementById('themeBtn').textContent = darkMode ? t().lightBtn : t().darkBtn;
    }
    function toggleLang(){
      lang = (lang === 'en') ? 'ar' : 'en';
      const cur = t();
      document.documentElement.dir = cur.dir;
      document.getElementById('langBtn').textContent = cur.langBtn;
      document.getElementById('themeBtn').textContent = darkMode ? cur.lightBtn : cur.darkBtn;
      document.getElementById('tBadge').textContent = cur.badge;
      document.getElementById('tScanNote').textContent = cur.scanNote;
      document.getElementById('tRefresh').textContent = cur.refresh;
      document.getElementById('tNewExam').textContent = cur.newExam;
      document.getElementById('tActiveQuiz').textContent = cur.activeQuiz;
      document.getElementById('tDupBtn').textContent = cur.dup;
      document.getElementById('tDelBtn').textContent = cur.del;
      document.getElementById('tSaveTop').textContent = cur.saveTop;
      document.getElementById('tabBuilder').textContent = cur.tabBuilder;
      document.getElementById('tabLayout').textContent = cur.tabLayout;
      document.getElementById('tabAnalytics').textContent = cur.tabAnalytics;
      document.getElementById('tabSettings').textContent = cur.tabSettings;
      document.getElementById('dirtyBadge').textContent = cur.unsaved;
      const of = cur.omrFields;
      document.getElementById('tOmrFieldsTitle').textContent = of.title;
      document.getElementById('tOmrFieldsSub').textContent = of.sub;
      document.getElementById('btnOmrAll').textContent = of.all;
      document.getElementById('btnOmrMin').textContent = of.min;
      document.getElementById('lblOmrSchool').textContent = of.school;
      document.getElementById('lblOmrTitle').textContent = of.examTitle;
      document.getElementById('lblOmrCode').textContent = of.code;
      document.getElementById('lblOmrSubject').textContent = of.subject;
      document.getElementById('lblOmrCurriculum').textContent = of.curriculum;
      document.getElementById('lblOmrTime').textContent = of.time;
      document.getElementById('lblOmrSummary').textContent = of.summary;
      document.getElementById('lblOmrStuName').textContent = of.stuName;
      document.getElementById('lblOmrStuId').textContent = of.stuId;
      document.getElementById('lblOmrScore').textContent = of.score;
      document.getElementById('lblOmrColHdr').textContent = of.colHdr;
      document.getElementById('lblOmrQNums').textContent = of.qNums;
      document.getElementById('lblOmrLetters').textContent = of.letters;
      document.getElementById('lblOmrCustomTitle').textContent = of.cTitle;
      document.getElementById('lblOmrCustomName').textContent = of.cName;
      document.getElementById('lblOmrCustomId').textContent = of.cId;
      document.getElementById('lblOmrCustomScore').textContent = of.cScore;
      document.getElementById('btnSaveLayoutTpl').textContent = of.saveTpl;
      document.getElementById('btnApplyLayoutAll').textContent = of.applyAll;
      document.getElementById('lblSaveLayoutDefault').textContent = of.saveDef;
      document.getElementById('tSavedTplLbl').textContent = of.savedTpls;
      document.getElementById('btnResetDefaultLayout').textContent = of.resetDef;
      renderAllViews();
    }
    function switchTab(tab){
      activeTab = tab;
      document.querySelectorAll('.tab').forEach(b => b.classList.toggle('active', b.dataset.tab === tab));
      ['builder','layout','analytics','settings'].forEach(p => {
        document.getElementById('pane-' + p).classList.toggle('hidden', p !== tab);
      });
      if (tab === 'analytics') loadAnalyticsAndResults();
    }

    function defaultPlacements(rtl){
      return rtl ? {
        SCHOOL_NAME:'HEADER_TOP_RIGHT', SCORE_BOX:'HEADER_TOP_CENTER', TEMPLATE_CODE:'HEADER_TOP_LEFT',
        EXAM_TITLE:'HEADER_MID_RIGHT', SUBJECT:'HEADER_MID_CENTER', EXAM_TIME:'HEADER_MID_LEFT',
        STUDENT_NAME:'HEADER_BOT_RIGHT', STUDENT_ID:'HEADER_BOT_LEFT', PAGE_NUMBER:'FOOTER_LEFT'
      } : {
        SCHOOL_NAME:'HEADER_TOP_LEFT', SCORE_BOX:'HEADER_TOP_CENTER', TEMPLATE_CODE:'HEADER_TOP_RIGHT',
        EXAM_TITLE:'HEADER_MID_LEFT', SUBJECT:'HEADER_MID_CENTER', EXAM_TIME:'HEADER_MID_RIGHT',
        STUDENT_NAME:'HEADER_BOT_LEFT', STUDENT_ID:'HEADER_BOT_RIGHT', PAGE_NUMBER:'FOOTER_RIGHT'
      };
    }

    function cloneQuiz(q){
      return JSON.parse(JSON.stringify(q));
    }

    function newEmptyDraft(){
      const qCount = 10;
      const questionTypes = {};
      const answerKey = {};
      for (let i = 1; i <= qCount; i++) {
        questionTypes[String(i)] = 'MULTI_CHOICE';
        answerKey[String(i)] = []; // unset until the teacher picks the answer
      }
      const defLay = hostSettings.defaultLayout || null;
      return {
        id: '',
        title: '',
        schoolName: hostSettings.schoolName || '',
        subject: hostSettings.defaultSubject || '',
        curriculum: hostSettings.defaultCurriculum || '',
        examTime: hostSettings.examTime || (lang === 'ar' ? 'ساعة واحدة' : '1 hour'),
        questionCount: qCount,
        choicesPerQuestion: 4,
        columnsCount: 1,
        scoringMode: hostSettings.defaultScoringMode || 'PARTIAL_CREDIT',
        pointsPerQuestion: hostSettings.defaultPointsPerQuestion || 1.0,
        templateCode: 'QG-' + Math.floor(1000 + Math.random() * 9000),
        answerKey,
        questionTypes,
        textAnswerKeys: {},
        customTypeDefs: {},
        questionContents: {},
        examPageCount: defLay ? Number(defLay.examPageCount || 0) : 0,
        examColumnCount: defLay ? Number(defLay.examColumnCount || 1) : 1,
        labelPlacements: defLay && defLay.labelPlacements ? cloneQuiz(defLay.labelPlacements) : defaultPlacements(lang === 'ar'),
        omrWidthCm: defLay ? Number(defLay.omrWidthCm || 8.5) : 8.5,
        omrPlacement: (defLay && defLay.omrPlacement) ? defLay.omrPlacement : 'TOP_RIGHT',
        omrFieldConfig: defLay && defLay.omrFieldConfig ? cloneQuiz(defLay.omrFieldConfig) : defaultOmrFieldConfig()
      };
    }

    function defaultOmrFieldConfig(){
      return {
        showTitle: true, showSchoolName: true, showCode: true,
        showSubject: true, showCurriculum: false, showExamTime: true, showQuestionSummary: true,
        showStudentName: true, showStudentId: true, showScoreBox: false,
        showColumnHeaders: true, showQuestionNumbers: true, showBubbleLetters: true,
        customTitleLabel: '', customNameLabel: '', customIdLabel: '', customScoreLabel: ''
      };
    }

    async function refreshAll(){
      const [qRes, cRes, sRes] = await Promise.all([
        fetch('/api/quizzes'),
        fetch('/api/custom-types'),
        fetch('/api/settings')
      ]);
      quizzes = await qRes.json();
      customTypes = await cRes.json();
      hostSettings = await sRes.json();
      populateSettingsForm();
      const sel = document.getElementById('quizSelect');
      const prev = selectedId || sel.value;
      sel.innerHTML = '';
      if (!quizzes.length) {
        const opt = document.createElement('option');
        opt.value = '';
        opt.textContent = '-- New Exam Draft --';
        sel.appendChild(opt);
        selectedId = '';
        if (!draft) draft = newEmptyDraft();
      } else {
        quizzes.forEach(q => {
          const opt = document.createElement('option');
          opt.value = q.id;
          opt.textContent = q.title + ' (' + q.templateCode + ')';
          sel.appendChild(opt);
        });
        selectedId = quizzes.some(q => q.id === prev) ? prev : quizzes[0].id;
        sel.value = selectedId;
        draft = cloneQuiz(quizzes.find(q => q.id === selectedId));
      }
      setDirty(false);
      renderAllViews();
      if (activeTab === 'analytics') loadAnalyticsAndResults();
    }

    function onQuizSelected(){
      const id = document.getElementById('quizSelect').value;
      selectedId = id;
      const found = quizzes.find(q => q.id === id);
      draft = found ? cloneQuiz(found) : newEmptyDraft();
      activeQ = 1;
      setDirty(false);
      renderAllViews();
      if (activeTab === 'analytics') loadAnalyticsAndResults();
    }

    function startNewDraft(){
      selectedId = '';
      draft = newEmptyDraft();
      activeQ = 1;
      setDirty(true);
      switchTab('builder');
      renderAllViews();
      document.getElementById('bTitle').focus();
    }

    function duplicateCurrentDraft(){
      if (!draft) return;
      draft = cloneQuiz(draft);
      draft.id = '';
      draft.title = (draft.title || 'Exam') + ' (Copy)';
      draft.templateCode = 'QG-' + Math.floor(1000 + Math.random() * 9000);
      selectedId = '';
      setDirty(true);
      switchTab('builder');
      renderAllViews();
    }

    function getAllCustomDefMap(){
      const map = Object.assign({}, (draft && draft.customTypeDefs) || {});
      customTypes.forEach(ct => { map[ct.id] = ct; });
      return map;
    }

    function resolveQuestionFormat(qNum){
      const key = String(qNum);
      const raw = (draft.questionTypes && draft.questionTypes[key]) || 'MULTI_CHOICE';
      const customMap = getAllCustomDefMap();
      if (raw.startsWith('CUSTOM:')) {
        const cid = raw.slice(7);
        const def = customMap[cid];
        if (def) {
          return {
            rawKey: raw, baseType: null, customType: def,
            options: def.optionLabels || ['A','B','C','D','E'],
            allowMultiple: !!def.allowMultiple, isYesNo: false, isTextAnswer: false
          };
        }
      }
      if (raw === 'SINGLE_CHOICE') {
        const cnt = Math.max(3, Math.min(5, Number(draft.choicesPerQuestion || 4)));
        return { rawKey: raw, baseType: raw, customType: null, options: ['A','B','C','D','E'].slice(0, cnt), allowMultiple: false, isYesNo: false, isTextAnswer: false };
      }
      if (raw === 'MULTI_CHOICE_3') {
        return { rawKey: raw, baseType: raw, customType: null, options: ['A','B','C'], allowMultiple: true, isYesNo: false, isTextAnswer: false };
      }
      if (raw === 'YES_NO') {
        return { rawKey: raw, baseType: raw, customType: null, options: ['Y','N'], allowMultiple: false, isYesNo: true, isTextAnswer: false };
      }
      if (raw === 'TEXT_ANSWER') {
        return { rawKey: raw, baseType: raw, customType: null, options: [], allowMultiple: false, isYesNo: false, isTextAnswer: true };
      }
      return { rawKey: 'MULTI_CHOICE', baseType: 'MULTI_CHOICE', customType: null, options: ['A','B','C','D'], allowMultiple: true, isYesNo: false, isTextAnswer: false };
    }

    function typeDisplayName(raw){
      if (raw && raw.startsWith('CUSTOM:')) {
        const def = getAllCustomDefMap()[raw.slice(7)];
        return def ? def.name : 'Custom';
      }
      return (t().types && t().types[raw]) || raw || 'Multi (4)';
    }

    function renderAllViews(){
      if (!draft) return;
      document.getElementById('quizMeta').textContent =
        draft.questionCount + ' Qs • Max ' + (Number(draft.questionCount || 0) * Number(draft.pointsPerQuestion || 1)).toFixed(1) + ' pts';
      document.getElementById('draftModeBadge').textContent = draft.id ? t().editing : t().creating;
      document.getElementById('tDelBtn').disabled = !draft.id;

      // Builder metadata inputs
      document.getElementById('bTitle').value = draft.title || '';
      document.getElementById('bSubject').value = draft.subject || '';
      document.getElementById('bCurriculum').value = draft.curriculum || '';
      document.getElementById('bSchool').value = draft.schoolName || '';
      document.getElementById('bTime').value = draft.examTime || '';
      document.getElementById('bCode').value = draft.templateCode || '';
      document.getElementById('bPts').value = draft.pointsPerQuestion || 1.0;
      document.getElementById('bQCount').value = draft.questionCount || 10;
      document.getElementById('bChoices').value = String(draft.choicesPerQuestion || 4);
      document.getElementById('bCols').value = String(draft.columnsCount || 1);
      document.getElementById('bScoring').value = draft.scoringMode || 'PARTIAL_CREDIT';

      // Layout inputs
      document.getElementById('lPages').value = String(draft.examPageCount || 0);
      document.getElementById('lCols').value = String(draft.examColumnCount || 1);
      const wVal = Number(draft.omrWidthCm || 8.5).toFixed(1);
      document.getElementById('lOmrWidth').value = (wVal === '8.0' || wVal === '9.0' || wVal === '9.5') ? wVal : '8.5';
      document.getElementById('lOmrPos').value = draft.omrPlacement || 'TOP_RIGHT';

      renderBulkTypeOptions();
      renderQuestionsEditor();
      renderLayoutDesigner();
      renderCustomTypesList();
    }

    function renderBulkTypeOptions(){
      const sel = document.getElementById('bulkTypeSelect');
      const prev = sel.value;
      sel.innerHTML = '';
      ['MULTI_CHOICE_3','MULTI_CHOICE','SINGLE_CHOICE','YES_NO','TEXT_ANSWER'].forEach(k => {
        const o = document.createElement('option');
        o.value = k;
        o.textContent = typeDisplayName(k);
        sel.appendChild(o);
      });
      Object.values(getAllCustomDefMap()).forEach(ct => {
        const o = document.createElement('option');
        o.value = 'CUSTOM:' + ct.id;
        o.textContent = ct.name + ' (' + (ct.optionLabels || []).length + ')';
        sel.appendChild(o);
      });
      if (prev) sel.value = prev;
    }

    function onMetaInput(){
      draft.title = document.getElementById('bTitle').value;
      draft.subject = document.getElementById('bSubject').value;
      draft.curriculum = document.getElementById('bCurriculum').value;
      draft.schoolName = document.getElementById('bSchool').value;
      draft.examTime = document.getElementById('bTime').value;
      draft.templateCode = document.getElementById('bCode').value;
      draft.pointsPerQuestion = Math.max(0.25, Math.min(100, Number(document.getElementById('bPts').value || 1)));
      draft.columnsCount = Number(document.getElementById('bCols').value || 1);
      draft.scoringMode = document.getElementById('bScoring').value;
      setDirty(true);
      renderLayoutDesigner();
    }

    function onChoicesChanged(){
      draft.choicesPerQuestion = Number(document.getElementById('bChoices').value || 4);
      setDirty(true);
      renderQuestionsEditor();
    }

    function onQuestionCountChanged(){
      const nextCnt = Math.max(1, Math.min(60, Math.round(Number(document.getElementById('bQCount').value || 1))));
      draft.questionCount = nextCnt;
      document.getElementById('bQCount').value = nextCnt;
      for (let i = 1; i <= nextCnt; i++) {
        const k = String(i);
        if (!draft.questionTypes[k]) draft.questionTypes[k] = 'MULTI_CHOICE';
        if (!draft.answerKey[k] && draft.questionTypes[k] !== 'TEXT_ANSWER') {
          const fmt = resolveQuestionFormat(i);
          draft.answerKey[k] = [];
        }
      }
      if (activeQ > nextCnt) activeQ = nextCnt;
      setDirty(true);
      renderQuestionsEditor();
    }

    function addQuestionToDraft(){
      if (draft.questionCount >= 60) return;
      draft.questionCount += 1;
      document.getElementById('bQCount').value = draft.questionCount;
      const k = String(draft.questionCount);
      draft.questionTypes[k] = draft.questionTypes[String(activeQ)] || 'MULTI_CHOICE';
      const fmt = resolveQuestionFormat(draft.questionCount);
      draft.answerKey[k] = [];
      activeQ = draft.questionCount;
      setDirty(true);
      renderQuestionsEditor();
    }

    function applyBulkQuestionType(){
      const raw = document.getElementById('bulkTypeSelect').value;
      if (!raw) return;
      for (let i = 1; i <= draft.questionCount; i++) {
        setQuestionType(i, raw, false);
      }
      setDirty(true);
      renderQuestionsEditor();
    }

    function setQuestionType(qNum, rawType, rerender = true){
      const k = String(qNum);
      draft.questionTypes[k] = rawType;
      if (rawType.startsWith('CUSTOM:')) {
        const cid = rawType.slice(7);
        const def = getAllCustomDefMap()[cid];
        if (def) draft.customTypeDefs[cid] = def;
      }
      const fmt = resolveQuestionFormat(qNum);
      if (fmt.isTextAnswer) {
        draft.answerKey[k] = [];
      } else {
        const cur = (draft.answerKey[k] || []).filter(o => fmt.options.includes(o));
        draft.answerKey[k] = fmt.allowMultiple ? cur : cur.slice(0, 1);
      }
      if (rerender) {
        setDirty(true);
        renderQuestionsEditor();
      }
    }

    function toggleBubbleAnswer(qNum, opt){
      const k = String(qNum);
      const fmt = resolveQuestionFormat(qNum);
      const cur = (draft.answerKey[k] || []).slice();
      if (!fmt.allowMultiple) {
        draft.answerKey[k] = [opt];
      } else {
        const idx = cur.indexOf(opt);
        if (idx >= 0) {
          if (cur.length > 1) cur.splice(idx, 1);
        } else {
          cur.push(opt);
        }
        draft.answerKey[k] = cur;
      }
      setDirty(true);
      renderQuestionsEditor();
    }

    function ensureContent(qNum){
      const k = String(qNum);
      if (!draft.questionContents) draft.questionContents = {};
      if (!draft.questionContents[k]) draft.questionContents[k] = { prompt:'', optionTexts:{} };
      if (!draft.questionContents[k].optionTexts) draft.questionContents[k].optionTexts = {};
      return draft.questionContents[k];
    }

    function setEditorMode(mode){
      editorMode = mode;
      renderQuestionsEditor();
    }

    function stepQuestion(delta){
      const next = activeQ + delta;
      if (next >= 1 && next <= draft.questionCount) {
        activeQ = next;
        renderQuestionsEditor();
      }
    }

    function renderQuestionsEditor(){
      document.getElementById('modeStepperBtn').classList.toggle('btn-primary', editorMode === 'stepper');
      document.getElementById('modeGridBtn').classList.toggle('btn-primary', editorMode === 'grid');
      document.getElementById('stepperPane').classList.toggle('hidden', editorMode !== 'stepper');
      document.getElementById('gridPane').classList.toggle('hidden', editorMode !== 'grid');

      const n = Number(draft.questionCount || 1);
      let writtenCount = 0;
      for (let i = 1; i <= n; i++) {
        const c = draft.questionContents && draft.questionContents[String(i)];
        if (c && ((c.prompt || '').trim() || Object.values(c.optionTexts || {}).some(v => (v || '').trim()))) writtenCount++;
      }
      document.getElementById('writtenSummary').textContent = writtenCount + ' / ' + n + ' written prompts';

      if (editorMode === 'stepper') {
        const pillsEl = document.getElementById('questionPills');
        pillsEl.innerHTML = '';
        for (let i = 1; i <= n; i++) {
          const b = document.createElement('button');
          b.type = 'button';
          const c = draft.questionContents && draft.questionContents[String(i)];
          const hasTxt = c && ((c.prompt || '').trim() || Object.values(c.optionTexts || {}).some(v => (v || '').trim()));
          b.className = 'q-pill' + (i === activeQ ? ' active' : '') + (hasTxt ? ' has-text' : '');
          b.textContent = String(i);
          b.onclick = () => { activeQ = i; renderQuestionsEditor(); };
          pillsEl.appendChild(b);
        }

        const q = activeQ;
        const k = String(q);
        const fmt = resolveQuestionFormat(q);
        const content = (draft.questionContents && draft.questionContents[k]) || { prompt:'', optionTexts:{} };
        const picks = (draft.answerKey && draft.answerKey[k]) || [];
        const card = document.getElementById('activeQuestionCard');

        let typeOpts = '';
        ['MULTI_CHOICE_3','MULTI_CHOICE','SINGLE_CHOICE','YES_NO','TEXT_ANSWER'].forEach(tk => {
          typeOpts += '<option value="' + tk + '"' + (fmt.rawKey === tk ? ' selected' : '') + '>' + esc(typeDisplayName(tk)) + '</option>';
        });
        Object.values(getAllCustomDefMap()).forEach(ct => {
          const val = 'CUSTOM:' + ct.id;
          typeOpts += '<option value="' + esc(val) + '"' + (fmt.rawKey === val ? ' selected' : '') + '>' + esc(ct.name) + '</option>';
        });

        let bodyHtml =
          '<div class="between">' +
            '<strong>' + t().qOf + q + t().of + n + '</strong>' +
            '<select class="inline-select" style="min-width:170px" onchange="setQuestionType(' + q + ', this.value)">' + typeOpts + '</select>' +
          '</div>' +
          '<label class="field"><span>' + t().promptLbl + '</span>' +
            '<textarea id="qPromptInput" placeholder="' + esc(t().promptPh) + '">' + esc(content.prompt || '') + '</textarea>' +
          '</label>';

        if (fmt.isTextAnswer) {
          const txtKey = (draft.textAnswerKeys && draft.textAnswerKeys[k]) || '';
          bodyHtml +=
            '<label class="field"><span>' + t().textKeyLbl + '</span>' +
              '<input id="qTextKeyInput" value="' + esc(txtKey) + '" placeholder="' + esc(t().textKeyPh) + '" />' +
            '</label>';
        } else if (fmt.isYesNo) {
          const ySel = picks.includes('Y');
          const nSel = picks.includes('N');
          bodyHtml +=
            '<div class="row-wrap">' +
              '<button type="button" class="btn ' + (ySel ? 'btn-primary' : '') + '" onclick="toggleBubbleAnswer(' + q + ',\'Y\')">Y • ' + t().yes + '</button>' +
              '<button type="button" class="btn ' + (nSel ? 'btn-primary' : '') + '" onclick="toggleBubbleAnswer(' + q + ',\'N\')">N • ' + t().no + '</button>' +
            '</div>';
        } else {
          fmt.options.forEach(opt => {
            const sel = picks.includes(opt);
            const oTxt = (content.optionTexts && content.optionTexts[opt]) || '';
            bodyHtml +=
              '<div class="opt-row">' +
                '<button type="button" class="bubble-btn' + (sel ? ' sel' : '') + '" onclick="toggleBubbleAnswer(' + q + ',\'' + esc(opt) + '\')">' + esc(opt) + '</button>' +
                '<input data-opt="' + esc(opt) + '" class="q-opt-input" value="' + esc(oTxt) + '" placeholder="' + esc(t().optPh + ' ' + opt) + '" />' +
              '</div>';
          });
        }
        card.innerHTML = bodyHtml;

        const pInp = document.getElementById('qPromptInput');
        if (pInp) {
          pInp.oninput = () => { ensureContent(q).prompt = pInp.value; setDirty(true); };
        }
        const tInp = document.getElementById('qTextKeyInput');
        if (tInp) {
          tInp.oninput = () => { draft.textAnswerKeys[k] = tInp.value; setDirty(true); };
        }
        card.querySelectorAll('.q-opt-input').forEach(inp => {
          inp.oninput = () => {
            ensureContent(q).optionTexts[inp.dataset.opt] = inp.value;
            setDirty(true);
          };
        });
      } else {
        const gp = document.getElementById('gridPane');
        gp.innerHTML = '';
        for (let i = 1; i <= n; i++) {
          const k = String(i);
          const fmt = resolveQuestionFormat(i);
          const picks = (draft.answerKey && draft.answerKey[k]) || [];
          const box = document.createElement('div');
          box.className = 'subcard';
          let html = '<div class="between" style="margin-bottom:8px"><strong>Q' + String(i).padStart(2,'0') + '</strong>' +
            '<span class="pill" style="background:var(--card);border:1px solid var(--border)">' + esc(typeDisplayName(fmt.rawKey)) + '</span></div>';
          if (fmt.isTextAnswer) {
            const val = (draft.textAnswerKeys && draft.textAnswerKeys[k]) || '';
            html += '<input data-gk="' + k + '" class="g-txt-key" value="' + esc(val) + '" placeholder="' + esc(t().textKeyPh) + '" />';
          } else {
            html += '<div class="row-wrap">';
            fmt.options.forEach(opt => {
              const sel = picks.includes(opt);
              html += '<button type="button" class="bubble-btn' + (sel ? ' sel' : '') + '" onclick="toggleBubbleAnswer(' + i + ',\'' + esc(opt) + '\')">' + esc(opt) + '</button>';
            });
            html += '</div>';
          }
          box.innerHTML = html;
          gp.appendChild(box);
        }
        gp.querySelectorAll('.g-txt-key').forEach(inp => {
          inp.oninput = () => { draft.textAnswerKeys[inp.dataset.gk] = inp.value; setDirty(true); };
        });
      }
    }

    function onLayoutChanged(){
      draft.examPageCount = Number(document.getElementById('lPages').value || 0);
      draft.examColumnCount = Number(document.getElementById('lCols').value || 1);
      draft.omrWidthCm = Number(document.getElementById('lOmrWidth').value || 8.5);
      draft.omrPlacement = document.getElementById('lOmrPos').value || 'TOP_RIGHT';
      setDirty(true);
      renderLayoutDesigner();
    }

    function ensureOmrFieldCfg(){
      if (!draft.omrFieldConfig) draft.omrFieldConfig = defaultOmrFieldConfig();
      return draft.omrFieldConfig;
    }

    function onOmrFieldChanged(){
      const cfg = ensureOmrFieldCfg();
      cfg.showSchoolName = document.getElementById('omrShowSchool').checked;
      cfg.showTitle = document.getElementById('omrShowTitle').checked;
      cfg.showCode = document.getElementById('omrShowCode').checked;
      cfg.showSubject = document.getElementById('omrShowSubject').checked;
      cfg.showCurriculum = document.getElementById('omrShowCurriculum').checked;
      cfg.showExamTime = document.getElementById('omrShowTime').checked;
      cfg.showQuestionSummary = document.getElementById('omrShowSummary').checked;
      cfg.showStudentName = document.getElementById('omrShowStudentName').checked;
      cfg.showStudentId = document.getElementById('omrShowStudentId').checked;
      cfg.showScoreBox = document.getElementById('omrShowScoreBox').checked;
      cfg.showColumnHeaders = document.getElementById('omrShowColHeaders').checked;
      cfg.showQuestionNumbers = document.getElementById('omrShowQNums').checked;
      cfg.showBubbleLetters = document.getElementById('omrShowBubbleLetters').checked;
      cfg.customTitleLabel = document.getElementById('omrCustomTitle').value;
      cfg.customNameLabel = document.getElementById('omrCustomName').value;
      cfg.customIdLabel = document.getElementById('omrCustomId').value;
      cfg.customScoreLabel = document.getElementById('omrCustomScore').value;
      setDirty(true);
    }

    function applyOmrPreset(showAll){
      const cfg = ensureOmrFieldCfg();
      cfg.showSchoolName = showAll;
      cfg.showTitle = showAll;
      cfg.showCode = showAll;
      cfg.showSubject = showAll;
      if (!showAll) cfg.showCurriculum = false;
      cfg.showExamTime = showAll;
      cfg.showQuestionSummary = showAll;
      cfg.showStudentName = showAll;
      cfg.showStudentId = showAll;
      cfg.showScoreBox = false;
      cfg.showColumnHeaders = showAll;
      cfg.showQuestionNumbers = showAll;
      cfg.showBubbleLetters = showAll;
      setDirty(true);
      renderLayoutDesigner();
    }

    function applyLayoutTemplateObj(tpl){
      if (!draft || !tpl) return;
      draft.examPageCount = Number(tpl.examPageCount || 0);
      draft.examColumnCount = Number(tpl.examColumnCount || 1);
      draft.omrWidthCm = Number(tpl.omrWidthCm || 8.5);
      draft.omrPlacement = tpl.omrPlacement || 'TOP_RIGHT';
      if (tpl.labelPlacements) draft.labelPlacements = cloneQuiz(tpl.labelPlacements);
      if (tpl.omrFieldConfig) draft.omrFieldConfig = cloneQuiz(tpl.omrFieldConfig);
      document.getElementById('lPages').value = String(draft.examPageCount);
      document.getElementById('lCols').value = String(draft.examColumnCount);
      const wVal = Number(draft.omrWidthCm || 8.5).toFixed(1);
      document.getElementById('lOmrWidth').value = (wVal === '8.0' || wVal === '9.0' || wVal === '9.5') ? wVal : '8.5';
      document.getElementById('lOmrPos').value = draft.omrPlacement;
      setDirty(true);
      renderLayoutDesigner();
    }

    function currentLayoutPayload(name){
      return {
        name: name || 'Default Layout',
        examPageCount: Number(draft.examPageCount || 0),
        examColumnCount: Number(draft.examColumnCount || 1),
        omrWidthCm: Number(draft.omrWidthCm || 8.5),
        omrPlacement: draft.omrPlacement || 'TOP_RIGHT',
        labelPlacements: draft.labelPlacements || defaultPlacements(lang === 'ar'),
        omrFieldConfig: ensureOmrFieldCfg()
      };
    }

    async function saveAsLayoutTemplatePrompt(){
      const msg = lang === 'ar' ? 'أدخل اسم قالب التخطيط:' : 'Enter a name for this layout template:';
      const name = prompt(msg, (draft && draft.title ? draft.title + ' Layout' : 'Exam Layout'));
      if (!name || !name.trim()) return;
      const setDef = !!(document.getElementById('chkSaveLayoutDefault') && document.getElementById('chkSaveLayoutDefault').checked);
      const payload = Object.assign(currentLayoutPayload(name.trim()), { setAsDefault: setDef });
      const res = await fetch('/api/layout-templates', {
        method: 'POST',
        headers: {'Content-Type':'application/json'},
        body: JSON.stringify(payload)
      });
      if (res.ok) {
        hostSettings = await res.json();
        renderSavedLayoutTemplates();
        toast(lang === 'ar' ? 'تم حفظ قالب التخطيط!' : 'Layout template saved!');
      } else {
        toast('Failed to save template.');
      }
    }

    async function deleteLayoutTemplateById(id){
      const res = await fetch('/api/layout-templates/' + encodeURIComponent(id), { method:'DELETE' });
      if (res.ok) {
        hostSettings = await res.json();
        renderSavedLayoutTemplates();
        toast(lang === 'ar' ? 'تم حذف القالب' : 'Template deleted');
      }
    }

    async function clearDefaultLayout(){
      const res = await fetch('/api/default-layout', { method:'DELETE' });
      if (res.ok) {
        hostSettings = await res.json();
        renderSavedLayoutTemplates();
        toast(lang === 'ar' ? 'تم مسح التخطيط الافتراضي' : 'Default layout reset');
      }
    }

    async function applyCurrentLayoutToAllExams(){
      const res = await fetch('/api/apply-layout-all', {
        method: 'POST',
        headers: {'Content-Type':'application/json'},
        body: JSON.stringify(currentLayoutPayload('Applied Layout'))
      });
      if (res.ok) {
        const data = await res.json();
        toast((lang === 'ar' ? 'تم تطبيق التخطيط على ' : 'Applied layout to ') + data.updatedCount + (lang === 'ar' ? ' اختبارات' : ' exam(s)'));
        await refreshAll();
      } else {
        toast('Failed to apply layout.');
      }
    }

    function renderSavedLayoutTemplates(){
      const row = document.getElementById('savedLayoutTemplatesRow');
      const resetBtn = document.getElementById('btnResetDefaultLayout');
      if (!row) return;
      row.innerHTML = '';
      const defLay = hostSettings.defaultLayout;
      if (resetBtn) resetBtn.classList.toggle('hidden', !defLay);
      if (defLay) {
        const b = document.createElement('button');
        b.type = 'button';
        b.className = 'palette-chip active';
        b.textContent = (t().omrFields && t().omrFields.defBadge) || 'Active Default';
        b.onclick = () => applyLayoutTemplateObj(defLay);
        row.appendChild(b);
      }
      const list = Array.isArray(hostSettings.savedLayoutTemplates) ? hostSettings.savedLayoutTemplates : [];
      list.forEach(tpl => {
        const wrap = document.createElement('span');
        wrap.className = 'palette-chip';
        wrap.style.display = 'inline-flex';
        wrap.style.alignItems = 'center';
        wrap.style.gap = '6px';
        const lbl = document.createElement('span');
        lbl.textContent = tpl.name;
        lbl.onclick = () => applyLayoutTemplateObj(tpl);
        const rm = document.createElement('span');
        rm.textContent = '×';
        rm.style.fontWeight = '700';
        rm.onclick = (ev) => { ev.stopPropagation(); deleteLayoutTemplateById(tpl.id); };
        wrap.appendChild(lbl);
        wrap.appendChild(rm);
        row.appendChild(wrap);
      });
      if (!defLay && !list.length) {
        row.innerHTML = '<span style="font-size:12px;color:var(--muted)">' + (lang === 'ar' ? 'لا توجد قوالب محفوظة بعد.' : 'No reusable templates saved yet.') + '</span>';
      }
    }

    function applyLabelPreset(rtl){
      draft.labelPlacements = defaultPlacements(rtl);
      setDirty(true);
      renderLayoutDesigner();
    }

    function hideSelectedLabel(){
      if (!selectedLabelId) return;
      draft.labelPlacements[selectedLabelId] = 'HIDDEN';
      setDirty(true);
      renderLayoutDesigner();
    }

    function moveLabelToZone(zone){
      if (!selectedLabelId) return;
      draft.labelPlacements[selectedLabelId] = zone;
      setDirty(true);
      renderLayoutDesigner();
    }

    function renderLayoutDesigner(){
      if (!draft) return;
      if (!draft.labelPlacements) draft.labelPlacements = defaultPlacements(false);
      renderSavedLayoutTemplates();
      const cfg = ensureOmrFieldCfg();
      document.getElementById('omrShowSchool').checked = cfg.showSchoolName !== false;
      document.getElementById('omrShowTitle').checked = cfg.showTitle !== false;
      document.getElementById('omrShowCode').checked = cfg.showCode !== false;
      document.getElementById('omrShowSubject').checked = cfg.showSubject !== false;
      document.getElementById('omrShowCurriculum').checked = !!cfg.showCurriculum;
      document.getElementById('omrShowTime').checked = cfg.showExamTime !== false;
      document.getElementById('omrShowSummary').checked = cfg.showQuestionSummary !== false;
      document.getElementById('omrShowStudentName').checked = cfg.showStudentName !== false;
      document.getElementById('omrShowStudentId').checked = cfg.showStudentId !== false;
      document.getElementById('omrShowScoreBox').checked = !!cfg.showScoreBox;
      document.getElementById('omrShowColHeaders').checked = cfg.showColumnHeaders !== false;
      document.getElementById('omrShowQNums').checked = cfg.showQuestionNumbers !== false;
      document.getElementById('omrShowBubbleLetters').checked = cfg.showBubbleLetters !== false;
      document.getElementById('omrCustomTitle').value = cfg.customTitleLabel || '';
      document.getElementById('omrCustomName').value = cfg.customNameLabel || '';
      document.getElementById('omrCustomId').value = cfg.customIdLabel || '';
      document.getElementById('omrCustomScore').value = cfg.customScoreLabel || '';
      const pal = document.getElementById('labelPalette');
      pal.innerHTML = '';
      ALL_LABELS.forEach(id => {
        const b = document.createElement('button');
        b.type = 'button';
        const zone = draft.labelPlacements[id] || 'HIDDEN';
        b.className = 'palette-chip' + (selectedLabelId === id ? ' active' : '');
        b.textContent = (t().labels[id] || id) + (zone === 'HIDDEN' ? ' (Hidden)' : '');
        b.onclick = () => { selectedLabelId = id; renderLayoutDesigner(); };
        pal.appendChild(b);
      });

      function fillZoneGrid(elId, zones){
        const el = document.getElementById(elId);
        el.innerHTML = '';
        zones.forEach(z => {
          const items = ALL_LABELS.filter(id => draft.labelPlacements[id] === z);
          const cell = document.createElement('div');
          cell.className = 'zone-box' + (items.length ? ' has-items' : '');
          cell.onclick = () => moveLabelToZone(z);
          if (!items.length) {
            cell.innerHTML = '<span style="font-size:11px;color:#94a3b8">+</span>';
          } else {
            items.forEach(id => {
              const chip = document.createElement('span');
              chip.className = 'zone-chip' + (selectedLabelId === id ? ' selected' : '');
              chip.textContent = t().labels[id] || id;
              chip.onclick = (ev) => { ev.stopPropagation(); selectedLabelId = id; renderLayoutDesigner(); };
              cell.appendChild(chip);
            });
          }
          el.appendChild(cell);
        });
      }
      fillZoneGrid('headerZoneGrid', HEADER_ZONES);
      fillZoneGrid('footerZoneGrid', FOOTER_ZONES);

      const omrW = Number(draft.omrWidthCm || 8.5).toFixed(1);
      const pos = draft.omrPlacement || 'TOP_RIGHT';
      document.getElementById('a4OmrBadge').textContent = pos === 'OFF' ? 'OMR Off' : ('OMR ' + omrW + 'cm • ' + pos.replace('_',' '));
      const eCols = Math.max(1, Math.min(3, Number(draft.examColumnCount || 1)));
      const colsEl = document.getElementById('a4ColsPreview');
      colsEl.style.gridTemplateColumns = 'repeat(' + eCols + ', 1fr)';
      colsEl.innerHTML = '';
      for (let c = 1; c <= eCols; c++) {
        colsEl.innerHTML += '<div style="border:1px solid #cbd5e1;border-radius:8px;padding:10px;background:#f8fafc;font-size:12px;color:#64748b;text-align:center">Col ' + c + '</div>';
      }
    }

    async function saveLayoutAndDefault(){
      const chk = document.getElementById('chkSaveLayoutDefault');
      const setDef = !!(chk && chk.checked);
      return saveCurrentExam(false, setDef);
    }

    async function saveCurrentExam(silent = false, setAsDefault = false){
      if (!draft) return null;
      if (!(draft.title || '').trim()) {
        toast('Please enter an exam title first.');
        switchTab('builder');
        document.getElementById('bTitle').focus();
        return null;
      }
      const isUpdate = !!(draft.id && draft.id.trim());
      const baseUrl = isUpdate ? ('/api/quizzes/' + encodeURIComponent(draft.id)) : '/api/quizzes';
      const url = setAsDefault ? (baseUrl + '?setAsDefault=1') : baseUrl;
      const method = isUpdate ? 'PUT' : 'POST';
      const res = await fetch(url, {
        method,
        headers: {'Content-Type':'application/json'},
        body: JSON.stringify(draft)
      });
      if (!res.ok) {
        const err = await res.json().catch(() => ({}));
        toast('Save failed: ' + (err.error || res.statusText));
        return null;
      }
      const saved = await res.json();
      selectedId = saved.id;
      draft = cloneQuiz(saved);
      setDirty(false);
      await refreshAll();
      if (!silent) toast(setAsDefault ? (lang === 'ar' ? 'تم حفظ التخطيط كافتراضي!' : 'Layout saved & set as default!') : 'Exam saved to mobile device!');
      return saved;
    }

    async function saveAndOpenA4(){
      const saved = await saveCurrentExam(true);
      if (!saved) return;
      switchTab('layout');
      downloadA4Pdf();
    }

    async function deleteCurrentQuiz(){
      if (!draft || !draft.id) return;
      if (!confirm('Delete "' + draft.title + '" from your mobile device?')) return;
      const res = await fetch('/api/quizzes/' + encodeURIComponent(draft.id), { method:'DELETE' });
      if (res.ok) {
        selectedId = null;
        draft = null;
        toast('Exam deleted.');
        await refreshAll();
      } else {
        toast('Could not delete exam.');
      }
    }

    async function ensureSavedId(){
      if (draft && draft.id && !dirty) return draft.id;
      const saved = await saveCurrentExam(true);
      return saved ? saved.id : null;
    }

    async function downloadQuizResource(resource){
      const id = await ensureSavedId();
      if (!id) return;
      window.location.href = '/api/quizzes/' + encodeURIComponent(id) + '/' + resource;
    }

    async function downloadA4Pdf(){
      const id = await ensureSavedId();
      if (!id) return;
      const incOmr = document.getElementById('chkIncOmr').checked ? '1' : '0';
      const incKey = document.getElementById('chkIncKey').checked ? '1' : '0';
      window.location.href = '/api/quizzes/' + encodeURIComponent(id) + '/exam.pdf?includeOmr=' + incOmr + '&includeKey=' + incKey;
    }

    async function downloadWordDocx(){
      const id = await ensureSavedId();
      if (!id) return;
      const incOmr = document.getElementById('chkIncOmr').checked ? '1' : '0';
      const incKey = document.getElementById('chkIncKey').checked ? '1' : '0';
      window.location.href = '/api/quizzes/' + encodeURIComponent(id) + '/exam.docx?includeOmr=' + incOmr + '&includeKey=' + incKey;
    }

    async function copyAiPrompt(){
      const id = await ensureSavedId();
      if (!id) return;
      const res = await fetch('/api/quizzes/' + encodeURIComponent(id) + '/ai-prompt?lang=' + lang);
      if (!res.ok) return toast('Failed to build AI prompt');
      const data = await res.json();
      const txt = data.prompt || '';
      if (navigator.clipboard && navigator.clipboard.writeText) {
        try {
          await navigator.clipboard.writeText(txt);
          toast('AI prompt & template table copied!');
          return;
        } catch (_) {}
      }
      const ta = document.createElement('textarea');
      ta.value = txt;
      ta.style.position = 'fixed';
      ta.style.opacity = '0';
      document.body.appendChild(ta);
      ta.select();
      document.execCommand('copy');
      document.body.removeChild(ta);
      toast('AI prompt & template table copied!');
    }

    async function importSpreadsheetFile(input){
      const file = input.files && input.files[0];
      if (!file) return;
      const id = await ensureSavedId();
      if (!id) { input.value = ''; return; }
      const buf = await file.arrayBuffer();
      const res = await fetch('/api/quizzes/' + encodeURIComponent(id) + '/import-spreadsheet', {
        method: 'POST',
        headers: {'Content-Type':'application/octet-stream'},
        body: buf
      });
      input.value = '';
      if (res.ok) {
        const data = await res.json();
        toast('Imported ' + data.importedCount + ' questions (' + data.writtenPromptCount + ' prompts)!');
        await refreshAll();
      } else {
        const err = await res.json().catch(() => ({}));
        toast('Import failed: ' + (err.error || res.statusText));
      }
    }

    function defaultTimePresetsForLang(){
      return (lang === 'ar')
        ? ['ساعة واحدة', 'ساعة ونصف', 'ساعتين', '3 ساعات']
        : ['1 hour', '1.5 hours', '2 hours', '3 hours'];
    }

    function renderTimePresets(){
      const row = document.getElementById('sTimePresetsRow');
      if (!row) return;
      const list = Array.isArray(hostSettings.examTimePresets) ? hostSettings.examTimePresets : defaultTimePresetsForLang();
      const current = (document.getElementById('sTime').value || '').trim();
      row.innerHTML = '';
      list.forEach(p => {
        const wrap = document.createElement('span');
        wrap.className = 'palette-chip' + (current === p ? ' active' : '');
        wrap.style.display = 'inline-flex';
        wrap.style.alignItems = 'center';
        wrap.style.gap = '6px';
        const lbl = document.createElement('span');
        lbl.textContent = p;
        lbl.onclick = () => {
          document.getElementById('sTime').value = p;
          renderTimePresets();
        };
        const rm = document.createElement('span');
        rm.textContent = '×';
        rm.style.fontWeight = '700';
        rm.style.opacity = '0.8';
        rm.onclick = (ev) => {
          ev.stopPropagation();
          hostSettings.examTimePresets = list.filter(x => x !== p);
          saveHostSettings();
        };
        wrap.appendChild(lbl);
        wrap.appendChild(rm);
        row.appendChild(wrap);
      });
    }

    function addHostTimePreset(){
      const inp = document.getElementById('sTime');
      const val = (inp.value || '').trim().slice(0, 40);
      if (!val) return;
      const list = Array.isArray(hostSettings.examTimePresets) ? hostSettings.examTimePresets.slice() : defaultTimePresetsForLang();
      if (!list.includes(val)) list.push(val);
      hostSettings.examTimePresets = list.slice(0, 12);
      saveHostSettings();
    }

    function resetHostTimePresets(){
      hostSettings.examTimePresets = defaultTimePresetsForLang();
      document.getElementById('sTime').value = hostSettings.examTimePresets[0];
      saveHostSettings();
    }

    function populateSettingsForm(){
      document.getElementById('sSchool').value = hostSettings.schoolName || '';
      document.getElementById('sSubject').value = hostSettings.defaultSubject || '';
      document.getElementById('sCurriculum').value = hostSettings.defaultCurriculum || '';
      document.getElementById('sTime').value = hostSettings.examTime || (lang === 'ar' ? 'ساعة واحدة' : '1 hour');
      document.getElementById('sScoring').value = hostSettings.defaultScoringMode || 'PARTIAL_CREDIT';
      document.getElementById('sPts').value = hostSettings.defaultPointsPerQuestion || 1.0;
      renderTimePresets();
    }

    async function saveHostSettings(){
      const presets = Array.isArray(hostSettings.examTimePresets) ? hostSettings.examTimePresets : defaultTimePresetsForLang();
      const payload = {
        schoolName: document.getElementById('sSchool').value,
        defaultSubject: document.getElementById('sSubject').value,
        defaultCurriculum: document.getElementById('sCurriculum').value,
        examTime: document.getElementById('sTime').value,
        examTimePresets: presets,
        defaultScoringMode: document.getElementById('sScoring').value,
        defaultPointsPerQuestion: Number(document.getElementById('sPts').value || 1.0)
      };
      const res = await fetch('/api/settings', {
        method: 'POST',
        headers: {'Content-Type':'application/json'},
        body: JSON.stringify(payload)
      });
      if (res.ok) {
        hostSettings = await res.json();
        populateSettingsForm();
        toast(lang === 'ar' ? 'تم حفظ الإعدادات على الهاتف!' : 'Exam defaults saved to mobile!');
      } else {
        toast(lang === 'ar' ? 'تعذر حفظ الإعدادات.' : 'Failed to save defaults.');
      }
    }

    function renderCustomTypesList(){
      const el = document.getElementById('customTypesList');
      if (!customTypes.length) {
        el.innerHTML = '<div class="subcard" style="color:var(--muted)">No custom question types yet. Create 2-6 option types anytime.</div>';
        return;
      }
      el.innerHTML = '';
      customTypes.forEach(ct => {
        const card = document.createElement('div');
        card.className = 'subcard between';
        card.innerHTML =
          '<div><strong>' + esc(ct.name) + '</strong>' +
          '<div style="font-size:12px;color:var(--muted)">' + esc((ct.optionLabels || []).join(', ')) +
          ' • ' + (ct.allowMultiple ? 'Multi-Selection' : 'Single Answer') + '</div></div>' +
          '<div class="row-wrap">' +
            '<button type="button" class="btn btn-sm" onclick="editCustomTypeById(\'' + esc(ct.id) + '\')">Edit</button>' +
            '<button type="button" class="btn btn-danger btn-sm" onclick="deleteCustomType(\'' + esc(ct.id) + '\')">Delete</button>' +
          '</div>';
        el.appendChild(card);
      });
    }

    function editCustomTypeById(id){
      const ct = customTypes.find(x => x.id === id);
      if (ct) openCustomTypeModal(ct);
    }

    function openCustomTypeModal(ct){
      document.getElementById('ctId').value = ct ? ct.id : '';
      document.getElementById('ctName').value = ct ? ct.name : '';
      document.getElementById('ctLabels').value = ct ? (ct.optionLabels || []).join(', ') : 'A, B, C, D, E';
      document.getElementById('ctAllowMulti').value = ct ? String(!!ct.allowMultiple) : 'true';
      document.getElementById('customTypeModal').style.display = 'grid';
    }
    function closeCustomTypeModal(){ document.getElementById('customTypeModal').style.display = 'none'; }

    async function submitCustomType(e){
      e.preventDefault();
      const labels = document.getElementById('ctLabels').value.split(',').map(s => s.trim().toUpperCase()).filter(Boolean);
      const payload = {
        id: document.getElementById('ctId').value || '',
        name: document.getElementById('ctName').value.trim(),
        optionLabels: labels,
        allowMultiple: document.getElementById('ctAllowMulti').value === 'true'
      };
      const res = await fetch('/api/custom-types', {
        method: 'POST',
        headers: {'Content-Type':'application/json'},
        body: JSON.stringify(payload)
      });
      if (res.ok) {
        closeCustomTypeModal();
        toast('Custom question type saved!');
        await refreshAll();
      } else {
        const err = await res.json().catch(() => ({}));
        toast('Error: ' + (err.error || 'Could not save'));
      }
    }

    async function deleteCustomType(id){
      const res = await fetch('/api/custom-types/' + encodeURIComponent(id), { method:'DELETE' });
      if (res.ok) {
        toast('Custom type deleted.');
        await refreshAll();
      }
    }

    async function loadAnalyticsAndResults(){
      if (!selectedId) {
        document.getElementById('kpiGrid').innerHTML = '';
        document.getElementById('histogram').innerHTML = '<div style="color:var(--muted)">Save or select an exam first.</div>';
        document.getElementById('itemTable').innerHTML = '';
        document.getElementById('resultsTable').innerHTML = '';
        return;
      }
      const eid = encodeURIComponent(selectedId);
      const [anaRes, resRes] = await Promise.all([
        fetch('/api/quizzes/' + eid + '/analytics'),
        fetch('/api/results?quizId=' + eid)
      ]);
      if (!anaRes.ok) return;
      const ana = await anaRes.json();
      const results = await resRes.json();
      renderDashboard(ana, results);
    }

    function showSheetPhoto(id, name){
      document.getElementById('photoTitle').textContent = name;
      document.getElementById('photoImg').src = '/api/results/' + encodeURIComponent(id) + '/image';
      document.getElementById('photoModal').style.display = 'grid';
    }

    function renderDashboard(ana, results){
      const kpis = [
        ['Students', ana.totalStudents],
        ['Mean Score', ana.meanPercentage + '%'],
        ['Median', ana.medianPercentage + '%'],
        ['Pass Rate (>=60%)', ana.passRate + '%'],
        ['High / Low', ana.highestPercentage + '% / ' + ana.lowestPercentage + '%']
      ];
      document.getElementById('kpiGrid').innerHTML = kpis.map(k =>
        '<div class="card"><div class="kpi-lbl">' + k[0] + '</div><div class="kpi-val">' + k[1] + '</div></div>'
      ).join('');
      const maxB = Math.max(1, ...ana.buckets.map(b => b.count));
      document.getElementById('histogram').innerHTML = ana.buckets.map(b => {
        const h = Math.max(6, Math.round((b.count / maxB) * 85));
        return '<div class="bar-col"><span style="font-size:12px;font-weight:700">' + b.count + '</span>' +
          '<div class="bar" style="height:' + h + '%"></div>' +
          '<span style="font-size:11px;color:var(--muted)">' + esc(b.label) + '</span></div>';
      }).join('');
      document.getElementById('itemTable').innerHTML = ana.questionStats.map(s => {
        const typeLbl = s.customTypeName || typeDisplayName(s.questionType);
        return '<tr><td>Q' + String(s.questionNumber).padStart(2,'0') + '</td>' +
          '<td><span class="pill" style="background:var(--surface)">' + esc(typeLbl) + '</span></td>' +
          '<td><strong>' + esc((s.correctOptions || []).join(',')) + '</strong></td>' +
          '<td>' + s.correctRate + '%</td>' +
          '<td>' + esc(s.topDistractor || '-') + '</td></tr>';
      }).join('');
      document.getElementById('resultsTable').innerHTML = results.length ? results.map(r => {
        const clr = r.percentage >= 80 ? '#059669' : (r.percentage >= 60 ? '#0d9488' : '#e11d48');
        const photoBtn = r.hasSheetImage
          ? '<button class="btn btn-sm" onclick="showSheetPhoto(\'' + esc(r.id) + '\',\'' + esc(r.studentName) + '\')">' + t().viewPhoto + '</button>'
          : '<span style="color:var(--muted)">-</span>';
        return '<tr><td><strong>' + esc(r.studentName) + '</strong></td>' +
          '<td>' + esc(r.studentCode || '-') + '</td>' +
          '<td>' + r.score + ' / ' + r.maxScore + '</td>' +
          '<td><span class="pill" style="background:' + clr + '22;color:' + clr + '">' + r.percentage + '%</span></td>' +
          '<td>' + r.correctCount + ' / ' + r.partialCount + ' / ' + r.wrongCount + ' / ' + r.blankCount + '</td>' +
          '<td>' + photoBtn + '</td></tr>';
      }).join('') : '<tr><td colspan="6" style="color:var(--muted)">No scanned sheets yet for this quiz.</td></tr>';
    }

    refreshAll();
  </script>
</body>
</html>
    """.trimIndent()
}
