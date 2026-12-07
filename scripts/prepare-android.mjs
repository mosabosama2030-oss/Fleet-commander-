import { existsSync } from "node:fs";
import { spawnSync } from "node:child_process";
import { resolve } from "node:path";

const androidDir = resolve("android");
const gradleWrapper = resolve(androidDir, process.platform === "win32" ? "gradlew.bat" : "gradlew");
const gradleSettings = [resolve(androidDir, "settings.gradle"), resolve(androidDir, "settings.gradle.kts")];

if (existsSync(androidDir)) {
  if (!existsSync(gradleWrapper) || !gradleSettings.some(existsSync)) {
    throw new Error("The android/ directory exists but is not a valid Capacitor Android project. Refusing to overwrite existing files.");
  }
  console.log("Using the existing Android platform project.");
  process.exit(0);
}

console.log("No android/ project found; generating the Capacitor Android platform.");
const command = process.platform === "win32" ? "npx.cmd" : "npx";
const result = spawnSync(command, ["cap", "add", "android"], { stdio: "inherit", shell: process.platform === "win32" });

if (result.error) throw result.error;
if (result.status !== 0) process.exit(result.status ?? 1);
if (!existsSync(gradleWrapper) || !gradleSettings.some(existsSync)) {
  throw new Error("Capacitor did not generate the expected Android Gradle project.");
}
console.log("Capacitor Android platform generated successfully.");
