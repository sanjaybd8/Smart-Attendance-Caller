# Smart Attendance Caller (Android / Java)

This is an offline-first Android starter implementation for attendance follow-up.

## Features in this build
- Import student directory CSV: `roll,name,student_phone,parent_phone`
- Import attendance CSV: `roll,status` (`P`/`Present` or `A`/`Absent`)
- Store records locally in SQLite
- List students and today's absentees
- Start a student-first call queue; offer parent call as follow-up
- Record manually selected call outcome
- Uses the handset SIM through Android's `ACTION_CALL`
- GitHub Actions workflow builds a debug APK

## Important limitations
- This does **not** silently detect whether a person answered. The user must return to the app and select an outcome.
- Android/OPPO ColorOS and carrier rules may require confirmation, restrict background calling, or affect dual-SIM selection. The app cannot guarantee unattended automatic calls or automatic SIM selection.
- Calls are initiated by the user's action. The queue advances after the user records an outcome.
- Use only college-authorized contact data. Inform students/parents of the purpose, respect opt-outs and applicable Indian telecom rules. Do not use for unsolicited bulk calling.

## CSV templates
Students:
```csv
roll,name,student_phone,parent_phone
1,Student One,9876543210,9876500001
2,Student Two,9876543211,9876500002
```
Attendance:
```csv
roll,status
1,P
2,A
```
The import parser expects simple comma-separated fields (no commas embedded in names).

## Build online
1. Create a **private** GitHub repository.
2. Upload the contents of this project (not the outer folder).
3. Commit to the `main` branch.
4. Open the repository's **Actions** tab.
5. Run **Build Android APK** (or push to main).
6. Download the `SmartAttendanceCaller-debug-apk` artifact and install it on the OPPO phone.
7. Grant the phone permission when prompted.

## Build locally
Use Android Studio with JDK 17 and Android Gradle Plugin 8.7.3. Run `gradle assembleDebug`.
