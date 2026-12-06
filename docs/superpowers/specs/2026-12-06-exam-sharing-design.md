# Sharing an exam with a colleague: design

Date: 2026-12-06
Status: waiting for approval

## Why

A teacher builds an exam in OptiGrade: the questions, the answer key, the answer-sheet layout and the scoring. A colleague in the same subject gives the same exam to his own classes. Today he has to re-create the whole exam by hand on his phone, and any slip in that copy means wrong grades.

The teacher should be able to send the exam, and the colleague should open it and start grading his own students' sheets straight away.

Sharing goes one way only. The colleague's results stay on his phone. Nothing comes back to the sender.

## Goals

- The sender can share an exam in two ways:
  - **As a file**, through the normal Android share sheet (WhatsApp, email, Bluetooth, Drive).
  - **As a QR code** on screen, which the colleague scans with OptiGrade when they meet in person.
- After import, the colleague's copy makes **the same answer sheet and grades it the same way** as the sender's. A sheet printed from either phone scans and grades correctly on both.
- If the same exam is sent again (for example after the sender fixes a wrong answer), the colleague can **update his copy**. He doesn't end up with a second exam.
- Everything works offline on both phones.

## Non-goals

- Sending results, rosters, classes or settings, in either direction.
- Keeping the two copies in sync. After import, the colleague's copy is his own and can be edited.
- Protecting the answer key with encryption or a password.
- Marking an exam as "received" in the exam list. That would need a database change, and nothing in the request needs it.
- Adding the sender's custom question types to the colleague's own type library. The exam already carries its own copy of the types it uses.
- Any change to the printed sheet.

## Anti-goals: these would make it a failure even if it "works"

- A received exam that prints different bubble positions or grades differently from the original. That gives silently wrong grades.
- An import that replaces the colleague's exam, or touches his results, without asking him first.
- A damaged or hostile file or code that crashes the app or creates a broken exam.
- A colleague whose students sat versions A and B, who receives only version A, and then grades the B sheets against the A key.

## Constraints

- Android, minSdk 24, offline. The app must not depend on Google Play services.
- **One new library: ZXing core** (`com.google.zxing:core`). It is pure Java and makes and reads QR codes. The app has no barcode library today.
- The app can't be built on the machine where this was designed. There's no Android SDK and no Gradle wrapper. The pure-Kotlin parts are tested here with a small harness. The camera screen, share sheet and dialogs can only be checked by reading the code here. The user builds the app, runs the Gradle tests and tries it on a phone.
- **JSON parsing:** the app uses Android's `org.json`.
  - Gradle tests that touch it must run under Robolectric, which the project already uses.
  - The harness here uses the reference `org.json` jar, which behaves differently in a few edge cases. For example, `optString` on a JSON `null` gives `"null"` on Android. The new code must not depend on those cases: use `has`/`isNull` checks. A green harness run is not proof on a device.
- The project is not a git repository, so this document is not committed.

## Approaches

**How the exam is written down.** Three options:

- **The spreadsheet export.** It has no sheet layout or scoring, so the colleague's sheet would come out different. Ruled out.
- **A full backup.** It carries results, rosters and settings that must not travel. Ruled out.
- **A new small exam format built on the backup's per-exam encoding. Chosen.** It already holds every field of an exam, and its decoder already cleans up bad input.

**How QR codes are made and read.** Three options:

- **ZXing for both making and reading. Chosen** (the user said "go with your pick").
  - One small free library, about 0.6 MB. Works offline on any phone and plugs into the camera code the app already has.
  - Weaker on very dense codes and at steep angles, which is why the codes are kept small (see the size limit below).
- **Google ML Kit to read, plus ZXing to make.** Reads better at angles and in poor light, but it's two libraries, about 3 MB more, and a Google dependency.
- **Writing our own QR reader.** No dependency, but a large job that is easy to get wrong.

## Design

### 1. The shared exam format (pure Kotlin, no Android)

**Shared encoding.** Move the per-exam encode/decode out of `OptiGradeBackupCodec` into a shared piece that the backup and sharing both use. Backups must stay byte-for-byte compatible, and a test checks this.

- Only the per-exam part is shared, never the whole backup snapshot.
- `studentCount` and results are never written into a shared exam. If an incoming file contains them, they are ignored.

**The file** is JSON:

```json
{ "kind": "optigrade-exam", "v": 1, "exams": [ { ...one exam... }, ... ] }
```

- Each exam has every field the backup writes for an exam, except `studentCount`, `createdAtMillis` and `updatedAtMillis`. The receiving phone sets those.
- A file holds one exam, or every version of a versioned exam (see section 2).
- The app recognises an exam file **by its content** (`kind` and `v`), never by its file name or type. Android apps like WhatsApp and Drive often send files as `application/octet-stream` with no usable extension.

**The QR code** holds one exam as plain ASCII text:

```
OG1:<Base45 of the Deflate-compressed UTF-8 compact JSON of one exam>
```

- **The QR uses its own compact JSON, not the file's exam object.**
  - Field names are short.
  - The answer key is one string, for example `B,D,AC,A`.
  - Values that match the app's defaults are left out: default question types, default sheet field settings, empty maps.
  - **Why:** measured on a 60-question exam, reusing the backup's exam encoding gives a code of about 1,200 to 1,300 characters, which is too dense to read reliably. The compact form gives about 300 characters for a 60-question Latin-title exam and about 400 for one with an Arabic title and some two-letter answers. That's roughly QR version 11 or 12, which reads easily from a screen.
  - **The cost:** a second encoding that someone has to keep in step with the exam fields. The equivalence test below is what catches drift.
- **What the QR leaves out:** the question texts, the A4 exam-paper layout (`questionContents`, `labelPlacements`, `examPageCount`, `examColumnCount`, `omrPlacement`) and `curriculum`. It keeps everything that decides how the answer sheet looks and how it is graded:
  - question count, columns, choices
  - question types, custom type definitions
  - answer key, text-answer keys
  - scoring
  - sheet width, sheet field settings and labels
  - title, subject, school name, exam time, exam code
- **Why Base45:** it keeps the code in the QR's compact alphanumeric mode. Arabic titles travel inside the compressed bytes, so reading the code never depends on how a scanner guesses the text encoding.
- **Size limit:** at most **970 characters** after encoding. That's exactly what QR version 20 holds at the medium error-correction level (1,000 would need version 21), the densest code a phone still reads reliably from another phone's screen.
  - A typical 60-question exam must come out under 500 characters, and a test checks this. The test exam has an Arabic title and school name, and some two-letter answers.
  - Custom question types and text-answer keys make the code bigger, but they still fit up to the limit.
  - If an exam is too big (for example, very long text-answer keys), the QR option says so and suggests sending the file instead.

**Reading a file or code (it is untrusted):**

- **Files:**
  - Refuse anything over **1 MB** without parsing it. A 60-question exam with full question texts is far below that.
  - Refuse a file with no exams or more than 26 exams. 26 is the app's version limit.
- **Codes:** refuse a code that doesn't start with `OG1:`, isn't valid Base45, or doesn't decompress. Limit decompression to 256 KB.
- **Version:** refuse `kind` values other than `optigrade-exam`. A newer `v` gets its own message: "This exam was made with a newer OptiGrade. Update the app to open it."
- **Exams:** every exam goes through the same clean-up the backup uses: length limits, range limits, unknown types reset. An exam without a title is refused.
  - **Partial files:** if any exam in a file is refused, the whole file is refused. A half-imported set of versions is worse than none.
- **Exam id:** kept only if it looks like an id, meaning 1 to 64 characters of letters, digits and `-`. Otherwise the exam gets a new id.

**The key test** is about results, not fields. For a few sample exams, including:

- one with custom question types, text answers and 3 columns
- one with column headers turned off
- one with an Arabic title

the exam after a file round trip and after a QR round trip must give exactly the same:

- sheet geometry: bubble positions, strip size, header letters and grid columns from `SheetSpec.fromQuiz`
- grading result for a fixed set of marked answers, from `OmrGrader.grade`

This is what "a sheet printed on either phone grades the same on both" means. It keeps holding when someone later adds a new layout field.

### 2. Exam versions travel together

If the exam belongs to a versioned set (codes like `MATH-A`, `MATH-B`, found with `ExamVersions.siblings`):

- **The share sheet lists every version it found**, with title and code, all ticked. The sender can untick some.
  - **Why unticking matters:** most exams keep the default code `QG-1001`. Two different exams that were each split into versions both end up as `QG-1001-A`, `QG-1001-B`, and so on, so the version lookup can mix them up.
- **The file holds every ticked version**, in version order.
- **The QR screen shows one code per ticked version**, with "Version A (1 of 3)" and previous/next buttons. After each successful scan, the colleague's phone offers "Scan the next version".

*My call; please check it.* Sending only the version you happened to tap would let the colleague grade B sheets against the A key, with only a warning.

### 3. Sending (sender's phone)

- **A Share button** is added to each exam card, next to Edit. It opens a small sheet:
  - **Send as a file**:
    - Writes the file to the app's cache and opens the Android share sheet through the existing FileProvider, the same way PDF exports do.
    - *Builder's call:* the file name, for example `<title>_<code>.optigrade`, and the MIME type. Import doesn't depend on either.
  - **Show QR code**:
    - Full screen: white background, screen brightness turned up while it's showing, the code as wide as the screen.
    - The exam title and version above it.
  - A line under both options: **"Anyone with this file or code can see the answers."**
- **If the exam is incomplete:** if some questions have no correct answer yet, the sheet says so ("Questions 2, 4 have no answer yet"). It still allows sending, because the colleague can fill them in. His app already blocks grading until every question has an answer.

### 4. Receiving (colleague's phone)

- **An "Import exam" action** goes in the exam list header, with two choices:
  - **From a file:** the system file picker, accepting any file type (`*/*`). This is the main, reliable path.
  - **Scan an exam code:**
    - A camera screen built on CameraX, which the app already uses. ZXing reads QR codes from the camera's grey-level image.
    - Codes that aren't OptiGrade codes get "This isn't an OptiGrade exam code".
    - Camera permission is handled the same way as in the scan screen.
- **"Open with OptiGrade" is a best-effort extra:**
  - The app also offers to open files shared to it or tapped in other apps. This uses intent filters for `application/json` and `application/octet-stream` on the main activity.
  - Some apps won't offer it, so we never tell users it always works.
  - Files that aren't exams get the same "not an OptiGrade exam" message.
- **Before anything is saved,** a summary appears:
  - title, subject, number of questions, versions included
  - "Answer key included"
  - an **Import** button and a **Cancel** button
- **If the exam is already on the phone** (same id), the colleague chooses:
  - **Replace my copy:** the exam is updated, and his scanned results stay linked to it. *Important:* results he has already graded keep the scores they got with the old key, because the app has no re-grade feature. The dialog says this in plain words.
  - **Keep both:** the received exam is saved as a new exam with a new id.
  - **Cancel.**

  A multi-version file asks once for the whole set, for example "2 of these 3 versions are already on this phone".
- **What import sets:** a new exam starts with 0 graded students. A replaced exam keeps the colleague's own graded count and creation date. `LocalOptiGradeRepository.saveQuiz` already does this.

### 5. Words on screen

All new text exists in English and Arabic:

- Screen text goes in `AppStrings`, in both `EnStrings` and the Arabic set.
- Status messages from the ViewModel follow its existing inline English/Arabic pattern, including Arabic numerals.

Error messages are specific:

- not an exam file
- made with a newer app
- file too large
- code damaged or unreadable
- exam too large for a code

## Testing

**Pure code, run in the harness here and in Gradle under Robolectric:**

- the equivalence test above
- file and QR round trips
- an Arabic title surviving a QR round trip
- the size limit: a 60-question exam fits, and an oversized one gets "too large"
- refusals:
  - wrong `kind`, newer `v`
  - an oversized file, an empty or 27-exam file
  - one bad exam in a set
  - a truncated code, invalid Base45, a decompression bomb
- id clean-up
- versions bundled in order
- `studentCount` and results never written, and ignored if present
- backup output unchanged after the shared encoding is moved out

**ZXing round trip (plain JUnit, in Gradle):** encode the QR text to a code image, read it back, and get the same text. This runs here only if ZXing's jar can be downloaded into the test harness.

**Android-only parts, checked by reading here and by the user on a phone:**

- the share sheet, QR screen and camera reader
- the import dialogs and "Open with"
- brightness

## Left to the builder

- The exact ZXing core version: the latest stable 3.5.x.
- The file name and extension, and the MIME type used for sending.
- A small Base45 encoder and decoder, as in RFC 9285. It's about 40 lines; no library is needed.
- Where the new pure code lives, the layout of the share sheet and QR screen, and how the camera reader is wired into the existing CameraX setup.
- Whether school name and exam time are filled from the colleague's own defaults when they're blank. Neither changes bubble positions.
