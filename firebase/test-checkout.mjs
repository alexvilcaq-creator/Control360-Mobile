import assert from 'node:assert/strict';
import { randomUUID } from 'node:crypto';

export async function verifyCheckout({
  db, admin, seller, worker, outsider, customer, productData,
  commit, check, doc, write, time, merge,
}) {
  const ids = [103, ...Array.from({ length: 29 }, (_, index) => 200 + index)];
  const products = ids.map((id) => doc(`productos/${id}`));
  await Promise.all(ids.slice(1).map((id) => db.doc(`productos/${id}`).set({
    ...productData, id, sku: `PRUEBA-${id}`, stock: 4, updatedAt: new Date(),
  })));
  const data = async (path) => (await db.doc(path).get()).data();
  const bothTimes = { time: ['createdAt', 'updatedAt'] };

  function draft(orderId, requested) {
    const key = randomUUID();
    const id = `${seller.uid}~${key}`;
    const path = doc(`reservasPedidos/${id}`);
    return { path, id, order: doc(`pedidos/${orderId}`), input: {
      id, orderId, requestKey: key, customerId: customer.id, customer: customer.name, sellerUid: seller.uid,
      seller: seller.name, requested, held: {}, items: [], totalCents: 0, state: 'reserving', lastMovement: null, resolutionNote: '',
    } };
  }

  const event = (order, id, status, actor) =>
    write(doc(`${order}/eventos/${id}`), {
      id: 301, status, actorUid: actor.uid, actor: actor.name, note: '',
    }, time('createdAt'));

  async function move(reservation, productId, kind, actor, { price, movementId = randomUUID() } = {}) {
    const ref = `productos/${productId}`;
    const product = await data(ref);
    const current = await data(reservation.path);
    const item = kind === 'reserve' ? {
      productId, quantity: current.requested[productId], sku: product.sku, name: product.name,
      locationId: product.locationId, priceCents: price ?? product.priceCents,
    } : current.held[productId];
    const held = { ...current.held };
    const adds = kind === 'reserve';
    if (adds) held[productId] = item;
    else delete held[productId];
    const heldDelta = adds ? item.quantity : -item.quantity;
    const delta = adds ? -item.quantity : kind === 'release' ? item.quantity : 0;
    const balance = product.stock + delta;
    return [
      write(ref, { stock: balance, heldStock: (product.heldStock ?? 0) + heldDelta, movementId }, merge('updatedAt')),
      write(doc(`movimientosStock/${movementId}`), {
        productId, previous: product.stock, delta, balance, reason: 'Prueba de reserva',
        actorUid: actor.uid, kind, reservationId: reservation.id, heldDelta,
      }, time('createdAt')),
      write(reservation.path, {
        held, lastMovement: movementId,
        ...(adds && { items: [...current.items, item], totalCents: current.totalCents + item.quantity * item.priceCents }),
      }, merge('updatedAt')),
    ];
  }

  async function publication(reservation, expected) {
    const draft = await data(reservation.path);
    return commit(seller, expected,
      write(reservation.path, { state: 'published' }, merge('updatedAt')),
      write(reservation.order, {
        id: draft.orderId, customerId: draft.customerId, customer: draft.customer, sellerUid: draft.sellerUid, seller: draft.seller,
        workerUid: null, worker: null, status: 'pending', totalCents: draft.totalCents, items: draft.items,
        eventId: 'published', paymentId: null, reservationId: reservation.id,
      }, bothTimes),
      event(reservation.order, 'published', 'pending', seller),
    );
  }

  const orderStage = (reservation, action, key, actor, other = {}) => [
    write(reservation.order, { status: action, eventId: key, ...other }, merge('updatedAt')),
    event(reservation.order, key, action, actor),
  ];

  const cancel = draft(121, Object.fromEntries(ids.map((id) => [id, 2])));
  await commit(worker, 403, write(cancel.path, cancel.input, bothTimes));
  await commit(seller, 200, write(cancel.path, cancel.input, bothTimes));
  await commit(seller, 403, write(cancel.path, { ...cancel.input, orderId: 124 }, bothTimes));
  await check(outsider, `/${cancel.path}`, 403);
  await check(worker, `/${cancel.order}`, 403);
  await commit(seller, 403, ...(await move(cancel, 103, 'reserve', seller, { price: 1 })));
  const first = await move(cancel, 103, 'reserve', seller);
  await commit(seller, 403, ...first.slice(0, 2));
  await commit(seller, 200, ...first);
  await commit(seller, 403, ...first);
  await commit(seller, 403, ...(await move(cancel, 103, 'reserve', seller)));
  await publication(cancel, 403);
  for (const id of ids.slice(1)) await commit(seller, 200, ...(await move(cancel, id, 'reserve', seller)));
  await publication(cancel, 200);
  assert.equal((await data(cancel.order)).totalCents, 30 * 2 * productData.priceCents);
  assert.equal((await data(cancel.order)).items.length, 30);
  await check(worker, `/${cancel.order}`, 200);
  await publication(cancel, 403);
  await commit(worker, 403, ...orderStage(cancel, 'canceling', 'worker-cancel', worker),
    write(cancel.path, { state: 'canceling' }, merge('updatedAt')));
  await commit(seller, 200, ...orderStage(cancel, 'canceling', 'cancel-begin', seller),
    write(cancel.path, { state: 'canceling' }, merge('updatedAt')));
  const closeCancellation = [
    ...orderStage(cancel, 'cancelled', 'cancel-done', seller),
    write(cancel.path, { state: 'cancelled' }, merge('updatedAt')),
  ];
  await commit(seller, 403, ...closeCancellation);
  const release = await move(cancel, 103, 'release', seller);
  await commit(seller, 200, ...release);
  await commit(seller, 403, ...release);
  for (const id of ids.slice(1)) await commit(seller, 200, ...(await move(cancel, id, 'release', seller)));
  await commit(seller, 200, ...closeCancellation);
  await Promise.all(products.map(async (path, index) => {
    const product = await data(path);
    assert.equal(product.heldStock, 0);
    assert.equal(product.stock, index === 0 ? 8 : 4);
  }));

  const delivered = draft(122, { 103: 3 });
  await commit(seller, 200, write(delivered.path, delivered.input, bothTimes));
  await commit(seller, 200, ...(await move(delivered, 103, 'reserve', seller)));
  await publication(delivered, 200);
  await commit(worker, 200, ...orderStage(delivered, 'accepted', 'accept', worker, { workerUid: worker.uid, worker: worker.name }));
  await commit(seller, 403, ...orderStage(delivered, 'canceling', 'late-cancel', seller),
    write(delivered.path, { state: 'canceling' }, merge('updatedAt')));
  await commit(worker, 200, ...orderStage(delivered, 'preparing', 'prepare', worker));
  await commit(worker, 200, ...orderStage(delivered, 'ready', 'ready', worker));
  await commit(seller, 403, ...orderStage(delivered, 'delivered', 'skip-dispatch', seller));
  await commit(seller, 200, ...orderStage(delivered, 'dispatching', 'dispatch-begin', seller),
    write(delivered.path, { state: 'dispatching' }, merge('updatedAt')));
  await commit(seller, 200, ...(await move(delivered, 103, 'dispatch', seller)));
  await commit(admin, 200, ...orderStage(delivered, 'delivered', 'dispatch-done', admin),
    write(delivered.path, { state: 'dispatched' }, merge('updatedAt')));
  assert.equal((await data(products[0])).stock, 5);
  assert.equal((await data(products[0])).heldStock, 0);

  const interrupted = draft(123, { 103: 2, 200: 99 });
  await commit(seller, 200, write(interrupted.path, interrupted.input, bothTimes));
  await commit(seller, 200, ...(await move(interrupted, 103, 'reserve', seller)));
  await commit(seller, 403, ...(await move(interrupted, 200, 'reserve', seller)));
  await commit(admin, 200, write(interrupted.path, { state: 'aborting' }, merge('updatedAt')));
  await commit(admin, 200, write(products[0], { active: false }, merge('updatedAt')));
  await check(seller, `/${products[0]}`, 200);
  await commit(seller, 200, ...(await move(interrupted, 103, 'release', seller)));
  await commit(admin, 200, write(interrupted.path, { state: 'aborted' }, merge('updatedAt')));
  await check(worker, `/${interrupted.order}`, 403);
  await check(seller, `/${products[0]}`, 403);
  await commit(admin, 200, write(products[0], { active: true }, merge('updatedAt')));
  assert.equal((await data(products[0])).stock, 5);

  const competitors = [draft(125, { 200: 4 }), draft(126, { 200: 4 })];
  for (const entry of competitors) await commit(seller, 200, write(entry.path, entry.input, bothTimes));
  const competingMoves = await Promise.all(competitors.map((entry) => move(entry, 200, 'reserve', seller)));
  const outcomes = await Promise.allSettled(competingMoves.map((writes) => commit(seller, 200, ...writes)));
  assert.equal(outcomes.filter((outcome) => outcome.status === 'fulfilled').length, 1);
  assert.match(String(outcomes.find((outcome) => outcome.status === 'rejected').reason), /PERMISSION_DENIED/);
  assert.equal((await data(products[1])).stock, 0);
  assert.equal((await data(products[1])).heldStock, 4);
  const winner = competitors[outcomes.findIndex((outcome) => outcome.status === 'fulfilled')];
  await commit(admin, 200, write(winner.path, { state: 'aborting' }, merge('updatedAt')));
  await commit(admin, 200, ...(await move(winner, 200, 'release', admin)));
  await commit(admin, 200, write(winner.path, { state: 'aborted' }, merge('updatedAt')));
  assert.equal((await data(products[1])).stock, 4);
  assert.equal((await data(products[1])).heldStock, 0);
}
