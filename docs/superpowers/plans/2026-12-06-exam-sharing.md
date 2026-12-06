# Exam Sharing Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** A teacher can send an exam to a colleague, as a file or as QR codes. The colleague imports it and gets an exam that prints the same answer sheet and grades it the same way.

**Architecture:**
- **Pure Kotlin under `com.example.share`** holds all the format logic:
  - the file codec and the compact QR codec
  - Base45
  - version bundling and import planning
  - ZXing make/read helpers
- **Android code stays thin:**
  - ViewModel state and actions
  - Compose sheets and dialogs
  - a CameraX analyzer
  - intent filters
- **Shared per-exam encoding:** the file format reuses the per-exam JSON encoding pulled out of `OptiGradeBackupCodec`.

**Tech Stack:** Kotlin 2.4, Jetpack Compose, Room, CameraX 1.5, `org.json` (Android), ZXing core 3.5.3, JUnit 4 + Robolectric 4.16.1.

**Spec:** `docs/superpowers/specs/2026-12-06-exam-sharing-design.md`

## Global Constraints

- minSdk 24, offline only, no Google Play services dependency.
- One new dependency only: `com.google.zxing:core:3.5.3`.
- **File format:** JSON root `{"kind":"optigrade-exam","v":1,"exams":[...]}`.
  - Recognised by content, never by file name or MIME type.
- **File limits:**
  - at most 1 MB (1,048,576 bytes), checked before parsing
  - 1 to 26 exams
- **QR text:** `OG1:` + Base45(raw Deflate(UTF-8 compact JSON)).
  - At most 970 characters (QR version 20-M; changed from 1,000 by controller ruling R5).
  - Inflate limit 262,144 bytes.
- **Exam id:** kept only if it matches `^[A-Za-z0-9-]{1,64}$`. Otherwise it gets a new UUID.
- **Never shared:** `studentCount`, results, roster, classes, settings.
  - Shared files never contain `studentCount`, `createdAtMillis` or `updatedAtMillis`.
  - Import ignores them if present.
- **Partial files:** one bad exam in a file refuses the whole file.
- **Bilingual text:**
  - screen text in `AppStrings` (`EnStrings` + the Arabic set)
  - ViewModel messages inline EN/AR, with `formatArabicNumerals(..., _arabicNumeralStyle.value)`
- **Fixed English copy** (Arabic equivalents required):
  - "Anyone with this file or code can see the answers."
  - "This exam was made with a newer OptiGrade. Update the app to open it."
  - "This isn't an OptiGrade exam code"
  - "Includes versions A, B, C"
  - "Version A (1 of 3)"
  - "Scan the next version"
  - "Answer key included"
- **No commits:** the project is not a git repository, so every task's last step is "update the task list", not "commit".
- **What gets tested where:**
  - Pure files are tested in the scratch harness and in Gradle.
  - Android-only code is checked by reading it here and by the user's Gradle build and phone test.

## Review Focus

1. **Cold start through "Open with" before the exam list has loaded.**
   - Expected: the "already on this phone" check still finds the colleague's exams.
   - Pinned in Task 7: the conflict check reads `repository.getAllQuizzesOnce()`, not `quizzesState`, and a test opens a code before collecting `quizzesState`.
2. **The camera reads the same code many times a second.**
   - Expected: one summary dialog, not a stack, and no second import.
   - Pinned in Task 7: `openSharedExamCode` called twice while an import is pending leaves the first pending import unchanged.
3. **An exam title with characters that can't go in a file name** (`/`, `:`, `?`, Arabic).
   - Expected: the file still shares under a safe, readable name.
   - Pinned in Task 3: `fileNameFor` test.
4. **Replace over an exam that already has graded results.**
   - Expected: the results stay linked and the graded count is kept.
   - Pinned in Task 7: a Robolectric test.
5. **A version set where some versions are already on the phone and some aren't.**
   - Expected: Replace updates the ones present and adds the rest. Keep both gives new ids only to the ones that clashed.
   - Pinned in Task 5.

---

## File map

| File | Responsibility |
|---|---|
| Create `app/src/main/java/com/example/backup/QuizJsonCodec.kt` | Per-exam JSON encode/decode shared by backup and sharing |
| Modify `app/src/main/java/com/example/backup/OptiGradeBackupManager.kt` | Use `QuizJsonCodec` for the `quizzes` array |
| Create `app/src/main/java/com/example/share/Base45.kt` | RFC 9285 Base45 |
| Create `app/src/main/java/com/example/share/SharedExamCodec.kt` | Exam file format, incoming-exam clean-up, file names, result types |
| Create `app/src/main/java/com/example/share/ExamQrPayload.kt` | Compact QR text for one exam |
| Create `app/src/main/java/com/example/share/ExamSharePlanner.kt` | Versions to share, import conflicts and resolution |
| Create `app/src/main/java/com/example/share/ExamQrCodes.kt` | ZXing: text → `BitMatrix`, grey image → text |
| Modify `gradle/libs.versions.toml`, `app/build.gradle.kts` | ZXing dependency |
| Modify `app/src/main/java/com/example/ui/OptiGradeViewModel.kt` | Share/import state and actions |
| Modify `app/src/main/java/com/example/MainActivity.kt`, `app/src/main/AndroidManifest.xml` | "Open with" / "Share to" intents |
| Create `app/src/main/java/com/example/ui/screens/ExamShareComponents.kt` | Share sheet, QR dialog, import dialog, code scanner |
| Modify `app/src/main/java/com/example/ui/screens/QuizzesScreen.kt` | Share button on cards, Import exam menu in header |
| Modify `app/src/main/java/com/example/i18n/AppStrings.kt` | New strings, EN and AR |
| Tests in `app/src/test/java/com/example/` | `QuizJsonCodecTest`, `Base45Test`, `SharedExamSamples`, `SharedExamCodecTest`, `ExamQrPayloadTest`, `ExamSharePlannerTest`, `ExamQrCodesTest`, plus tests added to `OmrEngineAndGraderTest` |

Tests that touch `org.json` carry `@RunWith(RobolectricTestRunner::class)` and `@Config(sdk = [36])`, the same as `OmrEngineAndGraderTest`. `ExamQrCodesTest` and `Base45Test` are plain JUnit.

---

### Task 1: Shared per-exam JSON encoding

**Files:**
- Create: `app/src/main/java/com/example/backup/QuizJsonCodec.kt`
- Modify: `app/src/main/java/com/example/backup/OptiGradeBackupManager.kt`: the `quizzes` encode block, about lines 141-171, and the decode block, about lines 317-351
- Test: `app/src/test/java/com/example/QuizJsonCodecTest.kt`
- Harness (scratchpad, not the repo):
  - add shims for `androidx.room.{Entity, ForeignKey, Index, PrimaryKey}`, `org.junit.runner.RunWith`, `org.robolectric.RobolectricTestRunner`, `org.robolectric.annotation.Config`
  - add `json-20180813.jar` (Gradle cache) and `zxing-dl/core-3.5.3.jar` to `run.sh`'s classpath

**Interfaces:**
- Produces:
  - `object QuizJsonCodec`
  - `fun encode(quiz: QuizTemplate, includeLocalStats: Boolean): JSONObject` writes the backup's exact keys. `studentCount`, `createdAtMillis` and `updatedAtMillis` are written only when `includeLocalStats` is true.
  - `fun decode(obj: JSONObject, now: Long): QuizTemplate?` uses today's backup decode rules. It returns null when `id` or `title` is blank, and sets `studentCount = 0` and both timestamps to `now` when they're absent.

- [ ] **Step 1: Set up the harness shims and classpath.**
  - Run an existing suite with `run.sh` to confirm it still compiles.
  - Expected: GradingSafeguardsTest 12/12.
- [ ] **Step 2: Write the failing tests.**
  - `encodeWithStatsWritesEveryBackupKey`: the key set equals the 26 keys the backup writes today, `OptiGradeBackupManager.kt` lines 143-168: id, title, schoolName, subject, curriculum, examTime, questionCount, choicesPerQuestion, columnsCount, scoringMode, pointsPerQuestion, templateCode, answerKeyJson, questionTypesJson, textAnswerKeysJson, customTypeDefsJson, questionContentsJson, examPageCount, examColumnCount, labelPlacementsJson, omrWidthCm, omrPlacement, omrFieldConfig, studentCount, createdAtMillis, updatedAtMillis.
  - `encodeWithoutStatsLeavesOutLocalFields`: no `studentCount`, `createdAtMillis` or `updatedAtMillis`.
  - `decodeOfEncodeGivesTheSameExam`: a sample with custom type, text answer, field config with `showColumnHeaders=false`, 3 columns and Arabic title. Assert `decode(encode(q, true), 0L) == q`.
    - Build the sample with `omrFieldConfig = ...` directly, not `withOmrFieldConfig`. The backup doesn't store the legacy `omrShow*` flags, and this task must not change that.
  - `decodeRefusesBlankIdOrTitle`: returns null.
  - `decodeClampsOutOfRangeNumbers`: `questionCount` 500 → 60, `columnsCount` 9 → 3.
- [ ] **Step 3: Run them and see them fail.**
  - Run: `run.sh com.example.QuizJsonCodecTest <files>`
  - Expected: COMPILE FAILED, unresolved `QuizJsonCodec`.
- [ ] **Step 4: Implement `QuizJsonCodec` by moving the two blocks out of the backup codec.**
  - `OptiGradeBackupCodec` then calls `QuizJsonCodec.encode(q, includeLocalStats = true)` and `QuizJsonCodec.decode(obj, now)`.
  - Nothing else in the backup changes.
- [ ] **Step 5: Run the tests and see them pass.**
  - Expected: 5/5.
  - The existing backup round-trip test (`OmrEngineAndGraderTest` about line 3457) is the backup compatibility check. It runs in Gradle only. Grep that the backup no longer has its own quiz `put(` lines.
- [ ] **Step 6: Update the task list.**

### Task 2: Base45

**Files:**
- Create: `app/src/main/java/com/example/share/Base45.kt`
- Test: `app/src/test/java/com/example/Base45Test.kt`

**Interfaces:**
- Produces:
  - `object Base45`
  - `fun encode(bytes: ByteArray): String`
  - `fun decode(text: String): ByteArray?`: null on any invalid input.

- [ ] **Step 1: Write the failing tests, using the RFC 9285 vectors.**
  - `encodesRfcExamples`:
    - `"AB"` → `"BB8"`
    - `"Hello!!"` → `"%69 VD92EX0"`
    - `"base-45"` → `"UJCLQE7W581"`
    - `"ietf!"` → `"QED8WEX0"`
  - `decodesRfcExamples`: the reverse of all four.
  - `roundTripsAllByteValues`: `ByteArray(256) { it.toByte() }`, plus lengths 0, 1 and 2.
  - `refusesBadInput`:
    - `"GGW"` → null (value 65536)
    - `"A"` → null (length % 3 == 1)
    - `"ab"` → null (lowercase is not in the alphabet)
- [ ] **Step 2: Run them and see them fail.** Expected: unresolved `Base45`.
- [ ] **Step 3: Implement it.** The alphabet is `0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZ $%*+-./:`.
- [ ] **Step 4: Run the tests and see them pass.** Expected: 4/4.
- [ ] **Step 5: Update the task list.**

### Task 3: The exam file

**Files:**
- Create: `app/src/main/java/com/example/share/SharedExamCodec.kt`
- Test: `app/src/test/java/com/example/SharedExamSamples.kt` (shared test data)
- Test: `app/src/test/java/com/example/SharedExamCodecTest.kt`

**Interfaces:**
- Consumes: `QuizJsonCodec.encode/decode` (Task 1).
- Produces:
  - `enum class SharedExamError { NOT_AN_EXAM, NEWER_VERSION, TOO_LARGE, TOO_MANY_EXAMS, DAMAGED }`
  - `sealed interface SharedExamResult`, with `data class Success(val exams: List<QuizTemplate>)` and `data class Failure(val error: SharedExamError)`
  - `object SharedExamCodec` with:
    - `const val KIND = "optigrade-exam"`
    - `const val FORMAT_VERSION = 1`
    - `const val MAX_FILE_BYTES = 1_048_576`
    - `const val MAX_EXAMS = 26`
    - `fun encodeFile(exams: List<QuizTemplate>): String`
    - `fun decodeFile(bytes: ByteArray, newId: () -> String = { UUID.randomUUID().toString() }): SharedExamResult`
    - `fun sanitizeIncoming(quiz: QuizTemplate, newId: () -> String): QuizTemplate?`: the clean-up used by both file and QR import.
    - `fun fileNameFor(quiz: QuizTemplate): String`
  - `SharedExamSamples` (test code): `mixed` (custom type, text answer, 3 columns, 12 questions), `noHeaders` (`showColumnHeaders=false`, 20 questions, 2 columns), `arabic` (Arabic title/school/subject, 60 questions, some two-letter answers, `PARTIAL_CREDIT`). It also has `fun marks(quiz): Map<Int, List<String>>`, a fixed mix of right, wrong and blank answers, and `fun textAnswers(quiz): Map<Int, String>`, one right and one wrong text answer where the quiz has text questions.
  - `fun assertSameSheetAndGrades(expected: QuizTemplate, actual: QuizTemplate)` (test code). It compares:
    - `SheetSpec.fromQuiz` → `OmrSheetGeometry.computeBubblePositions(spec)`, `spec.stripDimensionsCm`, `spec.headerLabels`, `spec.gridChoiceColumns`
    - `OmrGrader.grade(quiz, marks(expected), textAnswers(expected))` → `score`, `maxScore`, and every breakdown `status`

  **What `sanitizeIncoming` does:**
  - title is trimmed and capped at 100 characters, and blank → null
  - id is kept if it matches `^[A-Za-z0-9-]{1,64}$`, else `newId()`
  - types, custom definitions, answer key, text keys, contents and label placements go through the `QuizTemplate.sanitize*` functions, in that order
  - `studentCount = 0`

- [ ] **Step 1: Write the failing tests.**
  - `fileRoundTripKeepsSheetAndGrades`: for each sample, `assertSameSheetAndGrades(q, (decodeFile(encodeFile(listOf(q)).toByteArray()) as Success).exams.single())`.
  - `fileKeepsQuestionTextsAndExamPaperLayout`: `questionContents`, `labelPlacements`, `examPageCount`, `examColumnCount`, `omrPlacement` and `curriculum` survive.
  - `fileNeverCarriesLocalStats`: the encoded JSON text contains none of `studentCount`, `createdAtMillis`, `updatedAtMillis`. A file whose exam has `"studentCount":7` decodes with `studentCount == 0`.
  - `fileKeepsVersionOrder`: three exams in, the same three ids out in the same order.
  - `refusesNonExams`:
    - `"{not json"` → DAMAGED
    - `{"kind":"other","v":1,"exams":[]}` → NOT_AN_EXAM
    - a backup file's JSON → NOT_AN_EXAM
  - `refusesNewerVersion`: `"v":2` → NEWER_VERSION.
  - `refusesTooLarge`: 1,048,577 bytes → TOO_LARGE, without parsing (use bytes that aren't valid JSON).
  - `refusesEmptyOrTooManyExams`: 0 exams → DAMAGED, 27 exams → TOO_MANY_EXAMS.
  - `oneBadExamRefusesTheFile`: the second of three exams has a blank title → DAMAGED.
  - `oddIdsAreReplaced`: id `"../../etc"` → `newId()` result. Id `"3f2a9c1e-8b7d-4e6f-a1b2-c3d4e5f60718"` is kept.
  - `fileNameIsSafe`:
    - `fileNameFor(title = "Math / Algebra: T1?", templateCode = "QG-1001-A")` contains none of `/ \ : * ? " < > |` and ends with `.optigrade`
    - an Arabic title keeps its Arabic letters
    - a blank title gives `exam_<code>.optigrade`
- [ ] **Step 2: Run them and see them fail.** Expected: unresolved `SharedExamCodec`.
- [ ] **Step 3: Implement `SharedExamCodec`.**
  - Read `kind` and `v` with `has()`/`optString` defaults that don't depend on JSON-null handling.
  - An `exams` value that isn't an array → DAMAGED.
- [ ] **Step 4: Run the tests and see them pass.** Expected: 11/11.
- [ ] **Step 5: Update the task list.**

### Task 4: The compact QR text

**Files:**
- Create: `app/src/main/java/com/example/share/ExamQrPayload.kt`
- Test: `app/src/test/java/com/example/ExamQrPayloadTest.kt`

**Interfaces:**
- Consumes:
  - `Base45` (Task 2)
  - `SharedExamResult`, `SharedExamError`, `SharedExamCodec.sanitizeIncoming` (Task 3)
- Produces:
  - `object ExamQrPayload` with:
    - `const val PREFIX = "OG1:"`
    - `const val MAX_CHARS = 970` (ruling R5)
    - `const val MAX_INFLATED_BYTES = 262_144`
    - `fun encode(quiz: QuizTemplate): String?`: null when the result would exceed `MAX_CHARS`
    - `fun decode(text: String, newId: () -> String = { UUID.randomUUID().toString() }): SharedExamResult`
    - `fun isExamCode(text: String): Boolean`: the prefix check only
  - Decode errors:
    - wrong prefix → NOT_AN_EXAM
    - bad Base45, bad Deflate, inflated size over the limit, bad JSON → DAMAGED
    - `"v"` > 1 → NEWER_VERSION

**Compact JSON** (one object; leave a key out when its value equals the default shown):

| Key | Value | Default / when left out |
|---|---|---|
| `v` | 1 | always written |
| `i` | id | always written |
| `t`, `s`, `sn`, `et`, `c` | title, subject, schoolName, examTime, templateCode | `""` |
| `n`, `ch`, `co` | questionCount, choicesPerQuestion, columnsCount | always written |
| `m` | scoringMode name | always written |
| `p` | pointsPerQuestion | 1.0 |
| `w` | omrWidthCm | 8.5 |
| `k` | array of arrays: answers per question, index = question − 1, `[]` = unset | always written |
| `ty` | array of sanitized raw type strings per question | left out when every entry equals `QuestionType.fromRaw(null).name` |
| `tx` | object question → accepted text | empty |
| `cd` | object customId → `{"n": name, "o": [labels], "mu": allowMultiple}` | empty |
| `f` | object holding only the `OmrFieldConfig` fields that differ from `OmrFieldConfig()`, using `encodeOmrFieldConfigObj`'s names; decode starts from `OmrFieldConfig()` | equal to defaults |

Raw Deflate means `Deflater(9, true)` and `Inflater(true)`. The inflate loop stops and fails as soon as the output passes `MAX_INFLATED_BYTES`.

- [ ] **Step 1: Write the failing tests.**
  - `qrRoundTripKeepsSheetAndGrades`: for each `SharedExamSamples` exam, `assertSameSheetAndGrades(q, (decode(encode(q)!!) as Success).exams.single())`.
  - `arabicTitleSurvives`: the decoded `title`, `schoolName` and `subject` equal `SharedExamSamples.arabic`'s.
  - `qrTextIsPlainQrAlphanumeric`: every character of `encode(arabic)` is in Base45's alphabet or `"OG1:"`.
  - `typicalSixtyQuestionExamIsSmall`: `encode(SharedExamSamples.arabic)!!.length < 500`.
  - `oversizedExamIsRefused`: the 60-question exam with all questions `TEXT_ANSWER` and 200-character random text keys → `encode(...) == null`.
  - `qrLeavesOutQuestionTexts`: the decoded `questionContents` is empty and `curriculum` is `""`.
  - `refusesBadCodes`:
    - `"HELLO"` → NOT_AN_EXAM
    - `"OG1:"` + `"ab"` → DAMAGED
    - a valid code cut to half its length → DAMAGED
    - `"OG1:"` + Base45 of `Deflate("{\"v\":2,...}")` → NEWER_VERSION
  - `refusesDecompressionBomb`: `"OG1:"` + Base45(Deflate of 2 MB of `' '`) → DAMAGED. The test should finish in under 1 second.
- [ ] **Step 2: Run them and see them fail.** Expected: unresolved `ExamQrPayload`.
- [ ] **Step 3: Implement `ExamQrPayload` per the table above.**
  - Decode builds a `QuizTemplate` with app defaults for everything the code leaves out, then runs `SharedExamCodec.sanitizeIncoming`.
- [ ] **Step 4: Run the tests and see them pass.**
  - Expected: 8/8.
  - If `typicalSixtyQuestionExamIsSmall` fails, print the length and shorten the encoding. Never raise the 500 bound.
- [ ] **Step 5: Update the task list.**

### Task 5: Which versions travel, and import planning

**Files:**
- Create: `app/src/main/java/com/example/share/ExamSharePlanner.kt`
- Test: `app/src/test/java/com/example/ExamSharePlannerTest.kt` (plain JUnit)

**Interfaces:**
- Consumes: `ExamVersions.siblings` and `ExamVersions.versionLetter` (`omr/GradingSafeguards.kt`).
- Produces:
  - `enum class ExamImportChoice { REPLACE, KEEP_BOTH }`
  - `object ExamSharePlanner` with:
    - `fun versionsFor(quiz: QuizTemplate, all: List<QuizTemplate>): List<QuizTemplate>`: the quiz plus its siblings, sorted by version letter. Just `[quiz]` when it has no versions.
    - `fun alreadyHere(incoming: List<QuizTemplate>, existing: List<QuizTemplate>): List<QuizTemplate>`: the incoming exams whose id is already on the phone, in incoming order.
    - `fun resolve(incoming: List<QuizTemplate>, existingIds: Set<String>, choice: ExamImportChoice, newId: () -> String): List<QuizTemplate>`:
      - REPLACE: returns `incoming` unchanged.
      - KEEP_BOTH: gives `newId()` only to the exams whose id is in `existingIds`.

- [ ] **Step 1: Write the failing tests.**
  - `versionsComeInLetterOrder`: siblings C, A, B plus an unrelated exam → `[A, B, C]`.
  - `examWithoutVersionsTravelsAlone`.
  - `alreadyHereFindsTwoOfThree`.
  - `replaceKeepsIds`.
  - `keepBothRenamesOnlyTheClashes`: of A (clashes), B (clashes) and C (new), A and B get the new ids and C keeps its id.
- [ ] **Step 2: Run them and see them fail.**
- [ ] **Step 3: Implement it.**
- [ ] **Step 4: Run the tests and see them pass.** Expected: 5/5.
- [ ] **Step 5: Update the task list.**

### Task 6: Making and reading QR codes with ZXing

**Files:**
- Modify: `gradle/libs.versions.toml`. Add `zxing = "3.5.3"` under `[versions]`, and under `[libraries]`: `zxing-core = { group = "com.google.zxing", name = "core", version.ref = "zxing" }`.
- Modify: `app/build.gradle.kts`. Add `implementation(libs.zxing.core)` next to the camera libraries.
- Create: `app/src/main/java/com/example/share/ExamQrCodes.kt`
- Test: `app/src/test/java/com/example/ExamQrCodesTest.kt` (plain JUnit)

**Interfaces:**
- Consumes: `ExamQrPayload.encode` (Task 4), used for test data only.
- Produces:
  - `object ExamQrCodes` with:
    - `fun encode(text: String): BitMatrix`: `QRCodeWriter`, `ErrorCorrectionLevel.M`, margin 4, 1 pixel per module
    - `fun versionFor(text: String): Int`: `Encoder.encode(text, M).version.versionNumber`
    - `fun decode(luminance: ByteArray, width: Int, height: Int): String?`: `PlanarYUVLuminanceSource` → `HybridBinarizer` → `QRCodeReader` with `TRY_HARDER` and `POSSIBLE_FORMATS = [QR_CODE]`. Returns null on `NotFoundException`, `ChecksumException` or `FormatException`.

- [ ] **Step 1: Write the failing tests.**
  - `codeReadsBackFromAnImage`: render `encode(ExamQrPayload.encode(SharedExamSamples.arabic)!!)` at 6 pixels per module into a grey `ByteArray`, on a 40-pixel white border. `decode(...)` equals the text.
  - `codeReadsBackWhenBlurredAndTurned`: the same image after a 3×3 blur and a 90° turn still decodes.
  - `limitSizeIsVersionTwentyOrLess`: a 970-character string of Base45 characters (`ExamQrPayload.MAX_CHARS`) → `versionFor(...) <= 20` (ruling R5).
  - `plainPaperHasNoCode`: an all-white image → null.
- [ ] **Step 2: Run them and see them fail.** Expected: unresolved `ExamQrCodes`.
- [ ] **Step 3: Implement `ExamQrCodes` and add the Gradle lines.**
- [ ] **Step 4: Run the tests and see them pass.**
  - Expected: 4/4 in the harness, with the ZXing jar on the classpath.
- [ ] **Step 5: Update the task list.**

### Task 7: ViewModel, intents and messages

**Files:**
- Modify: `app/src/main/java/com/example/ui/OptiGradeViewModel.kt`
- Modify: `app/src/main/java/com/example/MainActivity.kt`
- Modify: `app/src/main/AndroidManifest.xml` (lines 23-33)
- Test: add to `app/src/test/java/com/example/OmrEngineAndGraderTest.kt`. Use its `runWithMainDispatcher` and `createTestViewModel`.

**Interfaces:**
- Consumes: Tasks 3-5.
- Produces:
  - `data class PendingExamImport(val exams: List<QuizTemplate>, val alreadyHere: List<QuizTemplate>)`
  - `val pendingExamImport: StateFlow<PendingExamImport?>`
  - `fun shareExamFile(context: Context, exams: List<QuizTemplate>)`:
    - writes `cacheDir/exports/<fileNameFor(exams.first())>`
    - shares with MIME `application/json` through `TemplateExporter.shareFile`'s FileProvider path
    - Mirror `exportExamExcelTemplate`.
  - `fun openSharedExamFile(context: Context, uri: Uri)`:
    - `BoundedIo.readAtMost(stream, SharedExamCodec.MAX_FILE_BYTES + 1)`
    - then `decodeFile`
    - on failure, sets `statusMessage`
  - `fun openSharedExamCode(text: String): Boolean`:
    - false when `!ExamQrPayload.isExamCode(text)`
    - otherwise decodes and returns true
    - ignored (returns true) while `pendingExamImport.value != null`
  - `fun confirmExamImport(choice: ExamImportChoice)`:
    - saves every exam from `ExamSharePlanner.resolve` with `repository.saveQuiz`
    - clears the pending import
    - sets the message "Imported N exam(s)"
  - `fun cancelExamImport()`
  - The "already here" check uses `repository.getAllQuizzesOnce()`.
  - Each `SharedExamError` maps to one EN/AR message:
    - NOT_AN_EXAM → "This file isn't an OptiGrade exam" (the scanner shows its own "This isn't an OptiGrade exam code")
    - NEWER_VERSION → the fixed copy
    - TOO_LARGE → "This file is too large to be an exam"
    - TOO_MANY_EXAMS → "This file has more exams than OptiGrade can open at once"
    - DAMAGED → "This exam file or code is damaged"
  - Manifest: on `.MainActivity`, add two intent filters, VIEW and SEND, each with category DEFAULT and data `mimeType` `application/json` and `application/octet-stream`. No BROWSABLE category.
  - `MainActivity`:
    - holds `incomingExamUri: MutableState<Uri?>`
    - fills it in `onCreate` and `onNewIntent` from `intent.data` (VIEW) or `EXTRA_STREAM` (SEND)
    - passes it to `OptiGradeApp(incomingExamUri, onIncomingHandled)`, which calls `viewModel.openSharedExamFile` in a `LaunchedEffect`

- [ ] **Step 1: Write the failing Robolectric tests.**
  - `` `opening an exam code asks before saving` ``:
    - `openSharedExamCode(ExamQrPayload.encode(sample)!!)` returns true
    - `pendingExamImport` becomes non-null within 5 s, with `alreadyHere` empty
    - `repo.getAllQuizzesOnce()` is still empty
    - `confirmExamImport(REPLACE)` → the repo holds one exam whose id equals the sample's
  - `` `replacing an exam keeps its graded results` ``:
    - save the sample and one `ScanResult` for it
    - open its QR text with `openSharedExamCode`
    - `alreadyHere.size == 1`
    - confirm REPLACE → `getQuizById(id).studentCount == 1`, and the result still has that `quizId`
  - `` `a second code while one is waiting is ignored` ``: open code A, then code B. `pendingExamImport.value.exams.single().id == A.id`.
  - `` `the already-here check works before the exam list loads` ``: save an exam, never collect `quizzesState`, open its code → `alreadyHere.size == 1`.
  - `` `a non-OptiGrade code is passed back to the scanner` ``: `openSharedExamCode("https://example.com") == false`, and `pendingExamImport.value == null`.
- [ ] **Step 2: Run them and see them fail.**
  - These can't run here. Confirm by grep that they reference only the interfaces above.
  - Gradle expectation before implementing: they don't compile.
- [ ] **Step 3: Implement the ViewModel members, intents and messages.**
- [ ] **Step 4: Verify by reading.**
  - Grep that every new ViewModel string has an Arabic branch.
  - Grep that the manifest's new filters sit inside `.MainActivity`.
  - Grep that `OptiGradeApp` handles the URI once and then clears it.
- [ ] **Step 5: Update the task list.**

### Task 8: Sharing screens on the sender's phone

**Files:**
- Create: `app/src/main/java/com/example/ui/screens/ExamShareComponents.kt` (the share half)
- Modify: `app/src/main/java/com/example/ui/screens/QuizzesScreen.kt`:
  - a share `IconButton` in `QuizCard`'s top-right `Row` (about lines 555-575), before Edit
  - new parameters `onShareExamFile: (List<QuizTemplate>) -> Unit` and `allQuizzes` access through `activeQuizzes`
- Modify: `app/src/main/java/com/example/MainActivity.kt`. Wire `onShareExamFile = { viewModel.shareExamFile(context, it) }` at both `QuizzesScreen` call sites, about lines 502 and 579.
- Modify: `app/src/main/java/com/example/i18n/AppStrings.kt`

**Interfaces:**
- Consumes:
  - `ExamSharePlanner.versionsFor`
  - `ExamQrPayload.encode`
  - `ExamQrCodes.encode`
  - `QuizTemplate.unkeyedQuestions()`
- Produces:
  - `@Composable fun ShareExamSheet(versions: List<QuizTemplate>, onSendFile: (List<QuizTemplate>) -> Unit, onShowQr: (List<QuizTemplate>) -> Unit, onDismiss: () -> Unit)`. It contains:
    - one ticked checkbox row per version (title + code), shown only when `versions.size > 1`
    - "Includes versions A, B, C" for the ticked ones
    - an "Questions 2, 4 have no answer yet" note when any ticked exam has `unkeyedQuestions()`
    - Send as a file and Show QR code buttons, both disabled when nothing is ticked
    - the fixed answers warning line
  - `@Composable fun ExamQrDialog(exams: List<QuizTemplate>, onDismiss: () -> Unit)`:
    - full screen, white background
    - sets `window.attributes.screenBrightness = 1f` while shown and restores it on dispose
    - title, "Version A (1 of 3)", previous/next
    - the code drawn from `BitMatrix` as a crisp bitmap, one square per module, filling the width
    - if `ExamQrPayload.encode` returns null: "This exam is too big for a code. Send it as a file instead."

- [ ] **Step 1: Add the AppStrings fields, EN and AR.** Grep that each new field appears in both `EnStrings` and the Arabic constructor.
- [ ] **Step 2: Implement `ShareExamSheet`, `ExamQrDialog` and the card button.**
- [ ] **Step 3: Verify by reading.**
  - Grep that no new composable takes `OptiGradeViewModel`.
  - Grep that brightness is restored in `onDispose`.
  - Grep that both `QuizzesScreen` call sites pass `onShareExamFile`.
- [ ] **Step 4: Update the task list.**

### Task 9: Import screens on the colleague's phone

**Files:**
- Modify: `app/src/main/java/com/example/ui/screens/ExamShareComponents.kt` (the import half)
- Modify: `app/src/main/java/com/example/ui/screens/QuizzesScreen.kt`:
  - an "Import exam" action in the header row, with a menu: From a file / Scan an exam code
  - an `OpenDocument` launcher for `arrayOf("*/*")`
  - new parameters `pendingExamImport: PendingExamImport?`, `onOpenSharedExamFile: (Uri) -> Unit`, `onOpenSharedExamCode: (String) -> Boolean`, `onConfirmExamImport: (ExamImportChoice) -> Unit`, `onCancelExamImport: () -> Unit`
- Modify: `app/src/main/java/com/example/MainActivity.kt`. Wire the new parameters to the ViewModel at both call sites.
- Modify: `app/src/main/java/com/example/i18n/AppStrings.kt`

**Interfaces:**
- Consumes: `PendingExamImport` and the ViewModel actions (Task 7), and `ExamQrCodes.decode` (Task 6).
- Produces:
  - `@Composable fun ExamImportDialog(pending: PendingExamImport, onConfirm: (ExamImportChoice) -> Unit, onCancel: () -> Unit)`:
    - summary: title, subject, question count, versions, "Answer key included"
    - When `alreadyHere` is empty: Import / Cancel.
    - Otherwise:
      - the text "2 of these 3 versions are already on this phone", or the single-exam form "You already have this exam"
      - the warning "Sheets you already graded keep their old scores"
      - Replace my copy / Keep both / Cancel
  - `@Composable fun ExamCodeScannerDialog(onCode: (String) -> Boolean, onDismiss: () -> Unit)`:
    - camera permission request, the same as `ScanScreen` (about lines 204-215)
    - CameraX `Preview` + `ImageAnalysis` (`STRATEGY_KEEP_ONLY_LATEST`); the analyzer copies the Y plane (respecting `rowStride`) into a `ByteArray` and calls `ExamQrCodes.decode` off the main thread
    - On a decoded text, post to main and call `onCode`:
      - true → stop analysis, vibrate, close
      - false → show "This isn't an OptiGrade exam code" for 2 s and keep scanning
    - Unbind the camera on dispose.
  - After a successful import whose exam has a version letter: a snackbar or status message with the action "Scan the next version", which reopens the scanner.

- [ ] **Step 1: Add the AppStrings fields, EN and AR.** Grep both sets.
- [ ] **Step 2: Implement `ExamImportDialog`, `ExamCodeScannerDialog` and the header menu.**
- [ ] **Step 3: Verify by reading.**
  - Grep that the analyzer calls `imageProxy.close()` on every path.
  - Grep that the camera is unbound in `onDispose`.
  - Grep that `ExamImportDialog` shows whenever `pendingExamImport != null`, including when the app was opened through "Open with" and the Quizzes tab is showing.
- [ ] **Step 4: Update the task list.**

### Task 10: Final checks

- [ ] **Step 1: Run every pure suite in the harness.**
  - Suites: `QuizJsonCodecTest`, `Base45Test`, `SharedExamCodecTest`, `ExamQrPayloadTest`, `ExamSharePlannerTest`, `ExamQrCodesTest`, plus the existing `GradingSafeguardsTest`, `SecurityLimitsTest`, `SheetOrientationTest` and `XlsxRoundTripCheck`.
  - Expected: all pass.
- [ ] **Step 2: Do a whole-change review against the spec and this plan's Review Focus.**
- [ ] **Step 3: Report.** List plainly what ran here, and what only the user's Gradle build and phone test can check:
  - Robolectric tests
  - Compose screens
  - camera reading on real phones
  - "Open with" from WhatsApp/Drive
