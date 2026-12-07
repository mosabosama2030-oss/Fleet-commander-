import assert from "node:assert/strict";
import { existsSync, readFileSync } from "node:fs";
import { dirname, resolve } from "node:path";
import { fileURLToPath } from "node:url";
import test from "node:test";

const root = resolve(dirname(fileURLToPath(import.meta.url)), "..");
const packageJson = JSON.parse(readFileSync(resolve(root, "package.json"), "utf8"));
const capacitorConfig = JSON.parse(readFileSync(resolve(root, "capacitor.config.json"), "utf8"));

test("uses the approved Android application ID", () => {
  assert.equal(capacitorConfig.appId, "com.mosaabai.fleetcommander");
});

test("uses the approved Capacitor 8 packages at one exact version", () => {
  assert.equal(packageJson.dependencies["@capacitor/core"], "8.6.0");
  assert.equal(packageJson.dependencies["@capacitor/android"], "8.6.0");
  assert.equal(packageJson.devDependencies["@capacitor/cli"], "8.6.0");
});

test("points Capacitor at the existing static web root", () => {
  assert.equal(capacitorConfig.webDir, "web");
  assert.ok(existsSync(resolve(root, "web/index.html")));
});

test("the Arabic RTL entry page and its local assets are present", () => {
  const html = readFileSync(resolve(root, "web/index.html"), "utf8");
  assert.match(html, /<html[^>]*lang="ar"[^>]*dir="rtl"/i);
  assert.ok(existsSync(resolve(root, "web/styles.css")));
  assert.ok(existsSync(resolve(root, "web/app.js")));
  assert.match(html, /href="\.\/styles\.css"/);
  assert.match(html, /src="\.\/app\.js"/);
});

test("defines explicit Android preparation and build scripts", () => {
  assert.equal(typeof packageJson.scripts["android:prepare"], "string");
  assert.equal(typeof packageJson.scripts["android:sync"], "string");
  assert.equal(typeof packageJson.scripts["android:build:debug"], "string");
});

test("ignores local dependency, Android build, and signing outputs", () => {
  const ignore = readFileSync(resolve(root, ".gitignore"), "utf8");
  for (const pattern of ["node_modules/", "android/**/build/", "android/local.properties", "*.jks", "*.keystore", ".env"]) {
    assert.ok(ignore.includes(pattern), `missing .gitignore pattern: ${pattern}`);
  }
});
