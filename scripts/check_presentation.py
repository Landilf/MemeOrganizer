"""Check Kotlin references to storage internals and repository implementations."""

from pathlib import Path
import re
import sys

ROOT = Path(__file__).resolve().parents[1]
PRESENTATION = ROOT / "app/src/main/java/ru/landilf/memeorganizer/presentation"
FORBIDDEN = re.compile(
    r"\bru\.landilf\.memeorganizer\.data\.(?:"
    r"storage\.(?:dao|database|entities|mappers|repository)\b"
    r"|(?:\w+\.)*\w+RepositoryImpl\b"
    r"|(?:\w+\.)*\*)"
)


def main():
    files = sorted(PRESENTATION.rglob("*.kt"))
    if not files:
        sys.exit("No presentation sources found")
    failed = False
    for path in files:
        for number, line in enumerate(path.read_text(encoding="utf-8").splitlines(), 1):
            if FORBIDDEN.search(line.partition("//")[0]):
                print(f"{path.relative_to(ROOT)}:{number}: use a domain contract: {line.strip()}")
                failed = True
    return int(failed)


if __name__ == "__main__":
    sys.exit(main())
