# ESBD Scan Pro — Android Project

**Brand:** ESolutionBD  
**Copyright:** © ESolutionBD By Firoz  
**Package:** `com.esolutionbd.esbdscanpro`

## এই প্রজেক্টে এখন যা কাজ করে
- Google ML Kit Document Scanner চালু করা
- ক্যামেরা ও গ্যালারি থেকে ডকুমেন্ট স্ক্যান (Google Play services scanner UI)
- অটো এজ ডিটেকশন/ক্রপ ও একাধিক পৃষ্ঠা (ML Kit scanner দ্বারা)
- PDF তৈরি করে অ্যাপের নিজস্ব `Scans` ফোল্ডারে সংরক্ষণ
- সংরক্ষিত PDF-এর তালিকা, ফাইল সাইজ ও তারিখ দেখা
- Android document picker দিয়ে Backup export; picker-এ Google Drive নির্বাচন করা গেলে Drive-এ সংরক্ষণ
- বাংলা/ইংরেজি হোম স্ক্রিন টেক্সট টগল

## প্রয়োজন
- Android Studio (Koala বা পরবর্তী সংস্করণ)
- JDK 17
- Android SDK 35
- প্রথমবার Gradle sync/build-এর জন্য ইন্টারনেট
- স্ক্যানারের জন্য Google Play services সমর্থিত Android ডিভাইস

## গুরুত্বপূর্ণ সীমাবদ্ধতা — প্রথম MVP
এটি একটি Android Studio source project, প্রস্তুত/সাইন করা APK নয়। এই পরিবেশে Android SDK/Gradle দিয়ে build ও বাস্তব ফোনে পরীক্ষা করা হয়নি। Google Drive-এর জন্য আলাদা OAuth sign-in/API sync এখনো যুক্ত হয়নি; Backup বাটন Android-এর Save As picker খোলে, সেখান থেকে Google Drive বেছে ফাইল সংরক্ষণ করা যায় (Drive অ্যাপ/প্রোভাইডার ইনস্টল ও সাইন-ইন থাকতে হবে)।

পরবর্তী উন্নয়ন ধাপে যুক্ত করতে হবে:
- পূর্ণ Google Drive OAuth, automatic backup/restore ও sync status
- PDF open/preview, rename, merge, split, reorder, compression
- OCR (Bangla + English), searchable PDF ও text export
- উন্নত image filters, manual crop adjustment
- PIN/biometric app lock, Premium subscription, settings ও privacy policy
- Android 15/16 সহ বিভিন্ন ডিভাইসে পরীক্ষা, release signing ও Play Store assets

## Build note
প্রথমবার Gradle Sync-এ dependency download করতে ইন্টারনেট লাগবে। Build error হলে Android Studio-এর Build Output সংরক্ষণ করে ডেভেলপমেন্টে ব্যবহার করতে হবে।

GitHub Actions workflow `.github/workflows/build-apk.yml`-এ debug APK build ও artifact upload করার জন্য রাখা হয়েছে।
