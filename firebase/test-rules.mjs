import assert from 'node:assert/strict';
import { randomUUID } from 'node:crypto';
import { execFile } from 'node:child_process';
import { mkdtemp, readFile, rm, writeFile } from 'node:fs/promises';
import { tmpdir } from 'node:os';
import { join } from 'node:path';
import { fileURLToPath } from 'node:url';
import { promisify } from 'node:util';
import { test } from 'node:test';
import { deleteApp, initializeApp } from 'firebase-admin/app';
import { getAuth } from 'firebase-admin/auth';
import { getFirestore, Timestamp } from 'firebase-admin/firestore';
import { verifyCheckout } from './test-checkout.mjs';

const projectId = 'demo-vendia';
const authHost = process.env.FIREBASE_AUTH_EMULATOR_HOST;
const firestoreHost = process.env.FIRESTORE_EMULATOR_HOST;
const local = /^(localhost|127\.0\.0\.1):\d+$/;
assert.match(authHost ?? '', local, 'Configura FIREBASE_AUTH_EMULATOR_HOST para el emulador local.');
assert.match(firestoreHost ?? '', local, 'Configura FIRESTORE_EMULATOR_HOST para el emulador local.');

const run = promisify(execFile);
const bootstrapPath = fileURLToPath(new URL('./bootstrap-admin.mjs', import.meta.url));
const staffPath = fileURLToPath(new URL('./link-staff.mjs', import.meta.url));
const importPath = fileURLToPath(new URL('./import-orders.mjs', import.meta.url));
const prefix = `projects/${projectId}/databases/(default)/documents`;
const firestoreUrl = `http://${firestoreHost}/v1/${prefix}`;

function value(data) {
  if (data === null) return { nullValue: null };
  if (data instanceof Timestamp) return { timestampValue: data.toDate().toISOString() };
  if (Array.isArray(data)) return { arrayValue: { values: data.map(value) } };
  if (typeof data === 'object') return { mapValue: { fields: documentFields(data) } };
  if (typeof data === 'number') return { integerValue: String(data) };
  if (typeof data === 'boolean') return { booleanValue: data };
  return { stringValue: data };
}

function documentFields(data) {
  return Object.fromEntries(Object.entries(data).map(([key, entry]) => [key, value(entry)]));
}

function write(path, data, { merge = false, time = [] } = {}) {
  return {
    update: { name: `${prefix}/${path}`, fields: documentFields(data) },
    ...(merge && { updateMask: { fieldPaths: Object.keys(data) } }),
    updateTransforms: time.map((fieldPath) => ({ fieldPath, setToServerValue: 'REQUEST_TIME' })),
  };
}

async function firestore(user, suffix, input, expected) {
  const response = await fetch(firestoreUrl + suffix, {
    method: 'POST',
    headers: { Authorization: `Bearer ${user.idToken}`, 'Content-Type': 'application/json' },
    body: JSON.stringify(input),
  });
  const result = await response.json();
  assert.equal(response.status, expected, JSON.stringify(result));
  return result;
}

const time = (field) => ({ time: [field] });
const merge = (field) => ({ merge: true, time: field ? [field] : [] });

test('Firebase aplica permisos y transacciones de operaciones para los tres roles', async () => {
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
  const documents = [];
  const temp = await mkdtemp(join(tmpdir(), 'vendia-rules-'));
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
    return { uid: user.uid, idToken, email, name };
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
  const commit = (user, expected, ...writes) => firestore(user, ':commit', { writes }, expected);
  const doc = (path) => {
    documents.push(db.doc(path));
    return path;
  };
  async function verifyAttendance(admin, seller, worker) {
    const limaDay = new Date(Date.now() - 5 * 60 * 60 * 1000).getUTCDay() || 7;
    const recordsByWorker = new Map();
    await check(admin, '/turnos', 200);
    await check(worker, '/turnos', 403);
    for (const [staff, other, id] of [[worker, seller, 108], [seller, worker, 5108]]) {
      const shift = doc(`turnos/${staff.uid}`);
      const shiftData = { name: 'Turno prueba', starts: '08:00', ends: '17:00',
        days: [limaDay % 7 + 1], pendingId: null, openId: null };
      await commit(staff, 403, write(shift, shiftData));
      await commit(admin, 200, write(shift, shiftData));
      await check(staff, `/${shift}`, 200);
      await check(other, `/${shift}`, 403);

      const entry = doc(`solicitudesAsistencia/${id}`);
      const request = (punchId, kind, openId) => ({
        id: punchId, workerUid: staff.uid, worker: staff.name, shift: shiftData.name, starts: shiftData.starts,
        ends: shiftData.ends, kind, openId, status: 'pending', reviewedAt: null, reviewer: null, note: null,
      });
      const punch = write(entry, request(id, 'in', null), time('createdAt'));
      const openEntry = write(shift, { pendingId: id }, merge());
      await commit(staff, 403, punch, openEntry);
      await commit(staff, 403, write(shift, { days: [limaDay] }, merge()));
      await commit(admin, 200, write(shift, { days: [limaDay] }, merge()));
      await commit(staff, 403, punch);
      await commit(staff, 200, punch, openEntry);
      await check(other, `/${entry}`, 403);

      const extra = doc(`solicitudesAsistencia/${id + 2}`);
      const duplicate = (kind, openId) => [
        write(extra, request(id + 2, kind, openId), time('createdAt')),
        write(shift, { pendingId: id + 2 }, merge())
      ];
      await commit(staff, 403, ...duplicate('in', null));
      const entryTime = (await db.doc(entry).get()).get('createdAt');
      const record = doc(`jornadas/${id}`);
      recordsByWorker.set(staff.uid, record);
      const review = { status: 'approved', reviewer: admin.name, note: '' };
      const approveEntry = [
        write(entry, review, merge('reviewedAt')),
        write(shift, { pendingId: null, openId: id, lastEntryAt: entryTime }, merge()),
        write(record, {
          id, workerUid: staff.uid, worker: staff.name, shift: shiftData.name, starts: shiftData.starts,
          ends: shiftData.ends, clockIn: entryTime, clockOut: null, exitId: null,
        }),
      ];
      await commit(staff, 403, ...approveEntry);
      await commit(admin, 403, ...approveEntry.slice(0, 2));
      await commit(admin, 200, ...approveEntry);
      await commit(staff, 403, ...duplicate('in', null));

      const exit = doc(`solicitudesAsistencia/${id + 1}`);
      await commit(staff, 200, write(exit, request(id + 1, 'out', id), time('createdAt')),
        write(shift, { pendingId: id + 1 }, merge()));
      await commit(staff, 403, ...duplicate('out', id));
      const exitTime = (await db.doc(exit).get()).get('createdAt');
      await commit(admin, 200, write(exit, review, merge('reviewedAt')),
        write(shift, { pendingId: null, openId: null, lastEntryAt: entryTime }, merge()),
        write(record, { clockOut: exitTime, exitId: id + 1 }, merge()));
      await check(staff, `/${record}`, 200);
      await check(admin, `/${record}`, 200);
      await check(other, `/${record}`, 403);
      const saved = await db.doc(record).get();
      assert.ok(saved.get('clockIn').isEqual(entryTime));
      assert.ok(saved.get('clockOut').isEqual(exitTime));
      await commit(staff, 403, ...duplicate('out', id));
      await commit(staff, 403, ...duplicate('in', null));
    }
    return recordsByWorker;
  }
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
      assert.match((await run(process.execPath, [staffPath, projectId, user.uid, role, user.name])).stdout, /personal vinculada/);
    }
    await assert.rejects(run(process.execPath, [staffPath, projectId, unknown.uid, 'admin', unknown.name]), /Uso:/);
    await assert.rejects(run(process.execPath, [staffPath, projectId, admin.uid, 'seller', admin.name]), /perfil asignado/);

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

    if (process.env.VENDIA_TEST_SCOPE === 'attendance') {
      await verifyAttendance(admin, seller, worker);
      return;
    }

    const category = doc('categorias/101');
    const location = doc('ubicaciones/102');
    const product = doc('productos/103');
    const movement = doc('movimientosStock/prueba');
    const categoryData = { id: 101, name: 'Categoría de prueba' };
    const locationKey = doc('ubicacionesClaves/a~01~e1');
    const locationData = { id: 102, zone: 'A', aisle: '01', shelf: 'E1', key: 'a~01~e1' };
    await commit(seller, 403, write(category, categoryData));
    await commit(admin, 403, write(location, locationData));
    await commit(admin, 200, write(category, categoryData), write(location, locationData), write(locationKey, { locationId: 102 }));
    await commit(admin, 403, write(doc('ubicaciones/6102'), { ...locationData, id: 6102 }), write(locationKey, { locationId: 6102 }));

    const legacyLocation = doc('ubicaciones/6103');
    const renamedKey = doc('ubicacionesClaves/e~02~e2');
    await db.doc(legacyLocation).set({ id: 6103, zone: 'E', aisle: '02', shelf: 'E1' });
    const renamed = { id: 6103, zone: 'E', aisle: '02', shelf: 'E2', key: 'e~02~e2' };
    await commit(worker, 403, write(legacyLocation, renamed), write(renamedKey, { locationId: 6103 }));
    await commit(admin, 200, write(legacyLocation, renamed), write(renamedKey, { locationId: 6103 }));
    const movedKey = doc('ubicacionesClaves/b~02~b1');
    const moved = { id: 6103, zone: 'B', aisle: '02', shelf: 'B1', key: 'b~02~b1' };
    await commit(admin, 403, write(legacyLocation, moved), write(movedKey, { locationId: 6103 }));
    await commit(admin, 200, write(legacyLocation, moved), write(movedKey, { locationId: 6103 }),
      { delete: `${prefix}/${renamedKey}` });
    const productData = {
      id: 103, sku: 'PRUEBA-103', name: 'Producto de prueba', description: '', barcode: null,
      categoryId: 101, locationId: 102, priceCents: 1250, minimum: 3, active: true,
      photoUrl: null, stock: 0, movementId: null,
    };
    await commit(admin, 403, write(product, { ...productData, stock: 50 }, time('updatedAt')));
    await commit(admin, 200, write(product, productData, time('updatedAt')));
    await check(seller, `/${product}`, 200);
    await check(worker, `/${location}`, 200);
    await commit(admin, 403, write(product, { locationId: 6199 }, merge('updatedAt')));
    await commit(admin, 200, write(product, { locationId: 6103 }, merge('updatedAt')));
    const pickingQuery = { structuredQuery: { from: [{ collectionId: 'productos' }], where: { compositeFilter: {
      op: 'AND', filters: [
        { fieldFilter: { field: { fieldPath: 'active' }, op: 'EQUAL', value: { booleanValue: true } } },
        { fieldFilter: { field: { fieldPath: '__name__' }, op: 'IN', value: {
          arrayValue: { values: [{ referenceValue: `${prefix}/${product}` }] },
        } } },
      ],
    } } } };
    const pickingRows = await firestore(worker, ':runQuery', pickingQuery, 200);
    assert.equal(pickingRows[0].document.fields.locationId.integerValue, '6103');
    assert.equal((await db.doc(legacyLocation).get()).get('shelf'), 'B1');
    await commit(admin, 200, write(product, { locationId: 102 }, merge('updatedAt')));
    await commit(seller, 403, write(product, { priceCents: 1 }, merge('updatedAt')));
    await commit(admin, 403, write(product, { stock: 8 }, merge('updatedAt')));
    const stockWrites = [
      write(product, { stock: 8, movementId: 'prueba' }, merge('updatedAt')),
      write(movement, { productId: 103, previous: 0, delta: 8, balance: 8, reason: 'Conteo', actorUid: admin.uid }, time('createdAt')),
    ];
    await commit(worker, 403, ...stockWrites);
    await commit(admin, 200, ...stockWrites);
    await commit(admin, 403, ...stockWrites);
    assert.equal((await db.doc(product).get()).get('stock'), 8);
    await check(worker, `/${movement}`, 403);
    await commit(admin, 200, write(product, { active: false }, merge('updatedAt')));
    await check(seller, `/${product}`, 403);
    await commit(admin, 200, write(product, { active: true }, merge('updatedAt')));

    const customer = doc('clientes/104');
    const customerData = {
      id: 104, name: 'Cliente registrado', document: '12345678',
      email: '', phone: '', sellerUid: seller.uid,
    };
    await commit(seller, 200, write(customer, customerData, time('createdAt')));
    await check(worker, `/${customer}`, 403);
    const order = doc('pedidos/105');
    const timestamp = Timestamp.now();
    const orderData = {
      id: 105, sellerUid: seller.uid, seller: seller.name, customer: customerData.name, customerId: 104,
      workerUid: null, worker: null, status: 'pending', totalCents: 2500,
      items: [{ productId: 103, name: productData.name, sku: productData.sku, quantity: 2, locationId: 102 }],
      eventId: null, paymentId: null, createdAt: timestamp, updatedAt: timestamp,
    };
    await commit(seller, 403, write(order, orderData));
    const source = join(temp, 'orders.json');
    const importedOrder = {
      id: 105, sellerUid: seller.uid, customerId: 104, workerUid: null, status: 'pending', totalCents: 2500,
      items: [{ productId: 103, quantity: 2 }],
      createdAt: timestamp.toDate().toISOString(), updatedAt: timestamp.toDate().toISOString(), payment: null,
    };
    await writeFile(source, JSON.stringify([importedOrder]));
    const importOrders = () => run(process.execPath, [importPath, projectId, source]);
    assert.match((await importOrders()).stdout, /importados: 1/);
    assert.match((await importOrders()).stdout, /Ya registrados: 1/);
    await check(seller, `/${order}`, 200);
    await check(worker, `/${order}`, 200);
    await check(unknown, `/${order}`, 403);
    const warehouseQuery = {
      structuredQuery: {
        from: [{ collectionId: 'pedidos' }],
        where: { compositeFilter: { op: 'OR', filters: [
          { fieldFilter: { field: { fieldPath: 'status' }, op: 'EQUAL', value: value('pending') } },
          { fieldFilter: { field: { fieldPath: 'workerUid' }, op: 'EQUAL', value: value(worker.uid) } },
        ] } },
      },
    };
    assert.equal((await firestore(worker, ':runQuery', warehouseQuery, 200))[0].document.name, `${prefix}/${order}`);

    const orderStep = (next, key, actor, assignment = {}) => [
      write(order, { status: next, eventId: key, ...assignment }, merge('updatedAt')),
      write(doc(`${order}/eventos/${key}`), { id: 106, status: next, actorUid: actor.uid, actor: actor.name, note: '' }, time('createdAt')),
    ];
    await commit(worker, 403, write(order, { status: 'ready' }, merge('updatedAt')));
    const takeOrder = orderStep('accepted', 'accept', worker, { workerUid: worker.uid, worker: worker.name });
    await commit(seller, 403, ...takeOrder);
    await commit(worker, 200, ...takeOrder);
    await commit(worker, 200, ...orderStep('preparing', 'prepare', worker));
    await commit(worker, 200, ...orderStep('ready', 'ready', worker));
    await commit(seller, 200, ...orderStep('delivered', 'deliver', seller));
    assert.equal((await db.doc(order).get()).get('status'), 'delivered');

    const payment = doc('cobros/107');
    const receiptData = {
      id: 107, orderId: 105, sellerUid: seller.uid, customer: customerData.name,
      cashierUid: seller.uid, cashier: seller.name, method: 'cash', amountCents: 2500, cashCents: 3000,
      changeCents: 500, reference: '', status: 'paid', voidReason: null, voidAt: null, voidUid: null,
    };
    const attach = write(order, { paymentId: 107 }, merge('updatedAt'));
    await commit(seller, 403, write(payment, { ...receiptData, amountCents: 1 }, time('createdAt')), attach);
    await commit(seller, 403, write(payment, receiptData, time('createdAt')));
    await commit(seller, 200, write(payment, receiptData, time('createdAt')), attach);
    await commit(seller, 403, write(payment, receiptData, time('createdAt')), attach);
    await check(worker, `/${payment}`, 403);
    const voidWrites = [
      write(payment, { status: 'voided', voidReason: 'Error de registro', voidUid: admin.uid }, merge('voidAt')),
      write(order, { paymentId: null }, merge('updatedAt')),
    ];
    await commit(seller, 403, ...voidWrites);
    await commit(admin, 200, ...voidWrites);
    const paidOrder = doc('pedidos/115');
    const importedPayment = doc('cobros/116');
    await writeFile(source, JSON.stringify([{
      ...importedOrder, id: 115, status: 'delivered',
      payment: { id: 116, cashierUid: seller.uid, method: 'cash', cashCents: 3000, reference: '', createdAt: importedOrder.createdAt },
    }]));
    assert.match((await importOrders()).stdout, /importados: 1/);
    assert.equal((await db.doc(paidOrder).get()).get('paymentId'), 116);
    assert.equal((await db.doc(importedPayment).get()).get('changeCents'), 500);

    const attendance = await verifyAttendance(admin, seller, worker);

    const incident = doc('incidencias/110');
    const incidentData = {
      id: 110, productId: 103, product: productData.name, reporterUid: worker.uid, reporter: worker.name,
      kind: 'damaged', description: 'Envase dañado', status: 'open', eventId: null,
    };
    await commit(seller, 403, write(incident, incidentData, time('createdAt')));
    await commit(worker, 200, write(incident, incidentData, time('createdAt')));
    const resolve = doc(`${incident}/eventos/resuelto`);
    await commit(admin, 200, write(incident, { status: 'resolved', eventId: 'resuelto' }, merge()),
      write(resolve, { status: 'resolved', reviewer: admin.name, note: '' }, time('createdAt')));
    await check(seller, `/${incident}`, 403);
    const read = doc(`lecturasAvisos/${worker.uid}/avisos/111`);
    await commit(seller, 403, write(read, {}, time('readAt')));
    await commit(worker, 200, write(read, {}, time('readAt')));

    await verifyCheckout({ db, admin, seller, worker, outsider: unknown, customer: customerData, productData,
      commit, check, doc, write, time, merge });

    await commit(seller, 403, write(sellerPath.slice(1), { active: false }, merge()));
    await commit(admin, 403, write(adminPath.slice(1), { name: 'Otro nombre' }, merge()));
    await commit(worker, 403, write(workerPath.slice(1), { role: 'seller' }, merge()));
    await commit(admin, 200, write(workerPath.slice(1), { role: 'seller', name: 'Almacén renovado' }, merge()));
    await check(worker, `/${attendance.get(worker.uid)}`, 200);
    await check(worker, `/${incident}`, 403);
    await commit(admin, 200, write(sellerPath.slice(1), { active: false }, merge()));
    await check(seller, sellerPath, 403);
    await check(seller, `/${product}`, 403);
    await check(admin, sellerPath, 200);
    await personal.doc(admin.uid).update({ active: false });
    await check(admin, '/personal', 403);
    await check(admin, workerPath, 403);
    await assert.rejects(bootstrap(admin.uid), /ya fue registrada/);
  } finally {
    const record = await bootstrapRecord.get();
    if (users.includes(record.get('uid'))) await bootstrapRecord.delete();
    await Promise.all(users.map((uid) => personal.doc(uid).delete()));
    await Promise.all(documents.map((reference) => reference.delete()));
    await rm(temp, { recursive: true, force: true });
    if (users.length) await auth.deleteUsers(users);
    await deleteApp(app);
  }
});
