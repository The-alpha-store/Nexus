#!/usr/bin/env python3
"""
Renames the Android package / applicationId across the whole project.

    python3 scripts/rename_package.py com.nexusforge.app com.yourcompany.yourapp

It is a full migration, not a find-and-replace on one file:
  * moves the source folders (main, test, androidTest) to match the new package;
  * rewrites `package` lines, imports, namespace, applicationId, manifest, ProGuard rules,
    FileProvider authority, docs and CI files;
  * leaves everything else alone, and refuses to run if the target already exists.

Android treats a different applicationId as a DIFFERENT APP: it installs next to the old one, does
not inherit its data, and (for Play) is a new listing. Release signing is unaffected: keep the same
keystore. Run a clean build afterwards:  ./gradlew clean assembleDebug
"""
import os, re, shutil, sys

TEXT_EXT = {".kt", ".java", ".kts", ".gradle", ".xml", ".pro", ".md", ".yml", ".yaml", ".properties", ".txt", ".json"}
SKIP_DIRS = {".git", ".gradle", "build", ".idea", "node_modules"}

def main(old: str, new: str) -> None:
    if not re.fullmatch(r"[a-z][a-z0-9_]*(\.[a-z][a-z0-9_]*)+", new):
        sys.exit(f"'{new}' is not a valid package name (lowercase, dot-separated, e.g. com.example.app)")
    old_path, new_path = old.replace(".", "/"), new.replace(".", "/")

    # 1) move source folders
    moved = 0
    for src_root in ("main", "test", "androidTest"):
        for lang in ("java", "kotlin"):
            base = os.path.join("app", "src", src_root, lang)
            src, dst = os.path.join(base, old_path), os.path.join(base, new_path)
            if os.path.isdir(src):
                if os.path.exists(dst):
                    sys.exit(f"Refusing to overwrite existing {dst}")
                os.makedirs(os.path.dirname(dst), exist_ok=True)
                shutil.move(src, dst)
                moved += 1
                # remove now-empty parent folders of the old package (com/nexusforge, ...)
                parent = os.path.dirname(src)
                while parent != base and os.path.isdir(parent) and not os.listdir(parent):
                    os.rmdir(parent)
                    parent = os.path.dirname(parent)

    # 2) rewrite text references
    changed = 0
    for dirpath, dirnames, filenames in os.walk("."):
        dirnames[:] = [d for d in dirnames if d not in SKIP_DIRS]
        for name in filenames:
            if os.path.splitext(name)[1] not in TEXT_EXT and name not in ("proguard-rules.pro",):
                continue
            path = os.path.join(dirpath, name)
            try:
                text = open(path, encoding="utf-8").read()
            except (UnicodeDecodeError, OSError):
                continue
            updated = text.replace(old, new).replace(old_path, new_path)
            if updated != text:
                open(path, "w", encoding="utf-8").write(updated)
                changed += 1
    print(f"Moved {moved} source folder(s); updated {changed} file(s): {old} -> {new}")

if __name__ == "__main__":
    if len(sys.argv) != 3:
        sys.exit(__doc__)
    main(sys.argv[1], sys.argv[2])
