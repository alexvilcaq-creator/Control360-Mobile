import assert from 'node:assert/strict';
import { randomUUID } from 'node:crypto';
import { execFile } from 'node:child_process';
import { readFile } from 'node:fs/promises';
import { fileURLToPath } from 'node:url';
import { promisify } from 'node:util';
import { test } from 'node:test';
import { deleteApp, initializeApp } from 'firebase-admin/app';
import { getAuth } from 'firebase-admin/auth';
import { getFirestore } from 'firebase-admin/firestore';

const projectId = 'demo-vendia';
const authHost = process.env.FIREBASE_AUTH_EMULATOR_HOST;
const firestoreHost = process.env.FIRESTORE_EMULATOR_HOST;
const local = /^(localhost|127\.0\.0\.1):\d+$/;
assert.match(authHost ?? '', local, 'Configura FIREBASE_AUTH_EMULATOR_HOST para el emulador local.');
assert.match(firestoreHost ?? '', local, 'Configura FIRESTORE_EMULATOR_HOST para el emulador local.');

const run = promisify(execFile);
const bootstrapPath = fileURLToPath(new URL('./bootstrap-admin.mjs', import.meta.url));
const firestoreUrl = `http://${firestoreHost}/v1/projects/${projectId}/databases/(default)/documents`;

test('Auth y reglas de Firestore aplican los permisos de personal', async () => {
  const rules = await readFile(new URL('../firestore.rules', import.meta.url), 'utf8');
  const upload = await fetch(`http://${firestoreHost}/emulator/v1/projects/${projectId}:securityRules`, {
    method: 'PUT',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ rules: { files: [{ content: rules }] } }),
  });
  assert.equal(upload.status, 200, await upload.text());

  const app = initializeApp({ projectId });
  const auth = getAuth(app);
  const db = getFirestore(app);
  const personal = db.collection('personal');
  const users = [];
  const bootstrapRecord = db.doc('_vendia/bootstrap');

  async function signInAs(name) {
    const email = `${name}-${randomUUID()}@vendia.test`;
    const password = randomUUID();
    const user = await auth.createUser({ email, password, displayName: name });
    users.push(user.uid);
    const response = await fetch(
      `http://${authHost}/identitytoolkit.googleapis.com/v1/accounts:signInWithPassword?key=demo-key`, {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ email, password, returnSecureToken: true }),
      },
    );
    assert.equal(response.status, 200);
    const { idToken } = await response.json();
    assert.ok(idToken);
    return { uid: user.uid, idToken, email };
  }

  async function check(user, path, expected, method = 'GET', fields) {
    const response = await fetch(`${firestoreUrl}${path}`, {
      method,
      headers: {
        ...(user && { Authorization: `Bearer ${user.idToken}` }),
        'Content-Type': 'application/json',
      },
      body: fields ? JSON.stringify({ fields }) : undefined,
    });
    assert.equal(response.status, expected, `${method} ${path}: ${await response.text()}`);
  }

  const bootstrap = (uid) => run(process.execPath, [bootstrapPath, projectId, uid]);
  try {
    const admin = await signInAs('administrador');
    const seller = await signInAs('vendedor');
    const worker = await signInAs('almacen');
    const unknown = await signInAs('sin-perfil');
    const sellerPath = `/personal/${seller.uid}`;
    const workerPath = `/personal/${worker.uid}`;
    const adminPath = `/personal/${admin.uid}`;

    assert.match((await bootstrap(admin.uid)).stdout, /inicial registrado/);
    assert.match((await bootstrap(admin.uid)).stdout, /ya estaba registrado/);
    await assert.rejects(bootstrap(unknown.uid), /ya fue registrada/);
    for (const [user, role] of [[seller, 'seller'], [worker, 'warehouse']]) {
      await personal.doc(user.uid).set({ name: role, role, email: user.email, active: true });
    }

    await check(null, adminPath, 403);
    await check(unknown, `/personal/${unknown.uid}`, 403);
    await check(admin, adminPath, 200);
    await check(admin, '/personal', 200);
    await check(admin, workerPath, 200);
    await check(admin, '/_vendia/bootstrap', 403);
    await check(seller, sellerPath, 200);
    await check(seller, workerPath, 403);
    await check(seller, '/personal', 403);
    await check(worker, workerPath, 200);
    await check(worker, sellerPath, 403);
    await check(worker, '/personal', 403);

    const adminRole = { role: { stringValue: 'admin' } };
    await check(seller, sellerPath, 403, 'PATCH', adminRole);
    await check(unknown, `/personal/${unknown.uid}`, 403, 'PATCH', adminRole);
    await check(admin, workerPath, 403, 'PATCH', adminRole);
    await check(admin, sellerPath, 403, 'DELETE');

    await personal.doc(seller.uid).update({ active: false });
    await check(seller, sellerPath, 403);
    await check(admin, sellerPath, 200);
    await personal.doc(admin.uid).update({ active: false });
    await check(admin, '/personal', 403);
    await check(admin, workerPath, 403);
    await assert.rejects(bootstrap(admin.uid), /ya fue registrada/);
  } finally {
    const record = await bootstrapRecord.get();
    if (users.includes(record.get('uid'))) await bootstrapRecord.delete();
    await Promise.all(users.map((uid) => personal.doc(uid).delete()));
    if (users.length) await auth.deleteUsers(users);
    await deleteApp(app);
  }
});
