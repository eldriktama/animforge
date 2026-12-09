const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_anim_01";
const BOB_UID = "bob_anim_02";

const [emulatorHost, emulatorPortStr] = (process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085").split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

function validProjectPayload(uid, createdAt = new Date(Date.now() - 5000)) {
  return {
    userId: uid,
    title: "Ksatria Cahaya Nusantara",
    prompt: "Seorang pendekar muda melompati atap kota futuristik saat hujan neon.",
    pipelineType: "HYBRID_ANIME",
    aspectRatio: "16:9",
    fps: 30,
    genre: "Aksi Cyberpunk",
    hookLine: "Dalam 3 detik, kota ini akan padam selamanya.",
    ctaText: "Ikuti episode berikutnya!",
    colorScriptMood: "Neon cyan melawan bayangan biru malam",
    musicDirection: "Synthwave dinamis 128 BPM dengan audio ducking -8dB saat narasi",
    qcSummary: "Kontinuitas 180 derajat terjaga, squash & stretch aktif pada lompatan.",
    qcScore: 96,
    episodeNumber: 1,
    previousProjectId: "",
    continuitySummary: "Raka (jaket cyan, syal emas) berhasil mengaktifkan menara timur dan bersiap menuju sektor utara.",
    narrationScript: "Malam itu, hujan turun membasahi atap kota Neo-Nusantara. Aku tahu hanya tersisa tiga detik sebelum jaringan utama padam selamanya.",
    audioDurationMs: 24500,
    characters: [
      {
        name: "Raka",
        role: "Protagonis",
        silhouette: "Jaket panjang mengalir, visor cyan",
        primaryColorHex: "#00E5FF",
        secondaryColorHex: "#1E293B",
        accentColorHex: "#FFB300",
        actingStyle: "Tegas dan lincah",
        secondaryPhysics: "Rambut & syal bereaksi terhadap angin"
      }
    ],
    scenes: [
      {
        sceneNumber: 1,
        title: "Lompatan Pembuka",
        durationSeconds: 4.5,
        shotType: "WIDE_SHOT",
        cameraAngle: "LOW_ANGLE",
        cameraMove: "TRACKING",
        lensMm: 24,
        characterAction: "RUN_CYCLE",
        expression: "DETERMINED",
        dialogue: "Malam itu, hujan turun membasahi atap kota Neo-Nusantara.",
        subtitleStyle: "KINETIC_BOLD",
        bgTopHex: "#081020",
        bgBottomHex: "#162A45",
        lightingHex: "#00E5FF",
        vfxType: "SPEED_LINES",
        foleySfx: "FOOTSTEPS_RUN",
        ambienceSfx: "NIGHT_WIND",
        transitionType: "WHIP_PAN"
      }
    ],
    directorNotes: [
      {
        department: "Cinematography",
        specialist: "Cinematic Camera Director",
        note: "Gunakan tracking low-angle 24mm untuk mempertegas skala gedung."
      }
    ],
    createdAt,
    updatedAt: createdAt
  };
}

before(async () => {
  const rules = fs.readFileSync("./firestore.rules", "utf8");
  testEnv = await initializeTestEnvironment({
    projectId: PROJECT_ID,
    firestore: {
      rules,
      host: emulatorHost,
      port: emulatorPort,
    },
  });
});

after(async () => {
  if (testEnv) {
    await testEnv.cleanup();
  }
});

beforeEach(async () => {
  if (testEnv) {
    await testEnv.clearFirestore();
  }
});

test("Unauthenticated user cannot read or write projects", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).collection("projects").get());
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).collection("projects").doc("proj_1")
      .set(validProjectPayload(ALICE_UID))
  );
});

test("Owner can create, update audioDurationMs & scenes, and delete project", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const projectsRef = aliceDb.collection("users").doc(ALICE_UID).collection("projects");

  await assertSucceeds(projectsRef.doc("proj_1").set(validProjectPayload(ALICE_UID)));
  await assertSucceeds(projectsRef.get());
  await assertSucceeds(
    projectsRef.doc("proj_1").update({
      audioDurationMs: 32000,
      title: "Ksatria Cahaya Ep 1",
      updatedAt: new Date(Date.now() - 1000)
    })
  );
  await assertSucceeds(projectsRef.doc("proj_1").delete());
});

test("Cross-user access is strictly denied", async () => {
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    await ctx.firestore().collection("users").doc(BOB_UID).collection("projects").doc("bob_proj")
      .set(validProjectPayload(BOB_UID));
  });

  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  await assertFails(aliceDb.collection("users").doc(BOB_UID).collection("projects").get());
  await assertFails(aliceDb.collection("users").doc(BOB_UID).collection("projects").doc("bob_proj").get());
});

test("Rejects invalid episodeNumber, @DocumentId id field, ghost keys, and immutable createdAt tampering", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const projectsRef = aliceDb.collection("users").doc(ALICE_UID).collection("projects");

  await assertFails(projectsRef.doc("p_bad_ep").set({ ...validProjectPayload(ALICE_UID), episodeNumber: 0 }));
  await assertFails(projectsRef.doc("p_id").set({ ...validProjectPayload(ALICE_UID), id: "p_id" }));
  await assertFails(projectsRef.doc("p_ghost").set({ ...validProjectPayload(ALICE_UID), isAdmin: true }));
  await assertFails(projectsRef.doc("p_future").set(validProjectPayload(ALICE_UID, new Date(Date.now() + 60000))));

  await assertSucceeds(projectsRef.doc("p_valid").set(validProjectPayload(ALICE_UID)));
  await assertFails(
    projectsRef.doc("p_valid").update({
      createdAt: new Date(Date.now() - 500),
      updatedAt: new Date(Date.now() - 500)
    })
  );
});
