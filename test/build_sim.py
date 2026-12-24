import os, subprocess, zipfile

ROOT = r"D:\backup\1\NotiBridge\test\ancs_peripheral"
JAVA = r"D:\backup\1\notimirror-car\tools\jdk\jdk-17.0.2\bin\java.exe"
JAVAC = r"D:\backup\1\notimirror-car\tools\jdk\jdk-17.0.2\bin\javac.exe"
AAPT2 = r"D:\backup\1\notimirror-car\tools\android-sdk\build-tools\34.0.0\aapt2.exe"
R8 = r"D:\backup\1\notimirror-car\tools\desugar\r8.jar"
APKSIGNER = r"D:\backup\1\notimirror-car\tools\android-sdk\build-tools\28.0.3\lib\apksigner.jar"
ANDROID_JAR = r"D:\backup\1\notimirror-car\tools\android-sdk\platforms\android-36\android.jar"
KEYSTORE = r"D:\backup\1\notimirror-car\test-key.jks"

CLASSES = os.path.join(ROOT, "classes")
DEX = os.path.join(ROOT, "dex")
os.makedirs(CLASSES, exist_ok=True)
os.makedirs(DEX, exist_ok=True)

# Compile Java
srcs = [
    os.path.join(ROOT, "src", "com", "example", "ancssim", "MainActivity.java"),
    os.path.join(ROOT, "src", "com", "example", "ancssim", "AncsPeripheralService.java"),
]
subprocess.run([JAVAC, "-source", "8", "-target", "8", "-bootclasspath", ANDROID_JAR,
                "-cp", ANDROID_JAR, "-d", CLASSES] + srcs, check=True)
print("javac OK")

# Jar + D8
jar = os.path.join(CLASSES, "sim.jar")
subprocess.run([r"D:\backup\1\notimirror-car\tools\jdk\jdk-17.0.2\bin\jar.exe",
                "cf", jar, "-C", CLASSES, "."], check=True)
subprocess.run([JAVA, "-cp", R8, "com.android.tools.r8.D8", "--release", "--min-api", "28",
                "--lib", ANDROID_JAR, "--output", DEX, jar], check=True)
print("D8 OK")

# Compile resources with aapt2
compiled_res = os.path.join(ROOT, "compiled_res")
os.makedirs(compiled_res, exist_ok=True)
print("aapt2 compile (none)")

# Link APK with manifest + dex (no res dir)
apk = os.path.join(ROOT, "ancs-sim-unsigned.apk")
subprocess.run([AAPT2, "link", "-o", apk,
                "-I", r"C:\Users\ZJZ\AppData\Local\apktool\framework\1.apk",
                "--min-sdk-version", "28", "--target-sdk-version", "35",
                "--manifest", os.path.join(ROOT, "AndroidManifest.xml")], check=True)
print("aapt2 link OK")

# Add classes.dex
with zipfile.ZipFile(apk, "a", zipfile.ZIP_STORED) as z:
    z.write(os.path.join(DEX, "classes.dex"), "classes.dex")
print("dex added")

# Sign
final = r"D:\backup\1\NotiBridge\test\ANCS-Simulator.apk"
subprocess.run([JAVA, "-jar", APKSIGNER, "sign",
                "--ks", KEYSTORE, "--ks-pass", "pass:android",
                "--key-pass", "pass:android", "--out", final, apk], check=True)
print("signed:", final, os.path.getsize(final))
