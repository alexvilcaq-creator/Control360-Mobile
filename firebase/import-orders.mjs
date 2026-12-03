import { readFile } from 'node:fs/promises';
import { getFirestore, Timestamp } from 'firebase-admin/firestore';
import { adminApp } from './admin-app.mjs';

const [projectId, source, ...extra] = process.argv.slice(2);
const statuses = ['pending', 'accepted', 'preparing', 'ready', 'delivered', 'cancelled'];
const methods = ['cash', 'card', 'yape', 'plin'];
const positive = (value) => Number.isSafeInteger(value) && value > 0;
const uid = (value) => typeof value === 'string' && value.length > 0 && value.length <= 128 && !value.includes('/');

function validPayment(payment, total) {
  if (payment === null) return true;
  return payment && positive(payment.id) && uid(payment.cashierUid) && methods.includes(payment.method) &&
    positive(total) && typeof payment.reference === 'string' && payment.reference.length <= 200 &&
    typeof payment.createdAt === 'string' && Number.isFinite(Date.parse(payment.createdAt)) &&
    (payment.method === 'cash'
      ? positive(payment.cashCents) && payment.cashCents >= total
      : payment.cashCents == null && payment.reference.trim().length > 0);
}

function readOrder(order) {
  if (!order || !positive(order.id) || !positive(order.customerId) || !uid(order.sellerUid) ||
      (order.workerUid != null && !uid(order.workerUid)) ||
      (['accepted', 'preparing', 'ready'].includes(order.status) && !uid(order.workerUid)) ||
      !statuses.includes(order.status) || !Number.isSafeInteger(order.totalCents) || order.totalCents < 0 ||
      !validPayment(order.payment, order.totalCents) ||
      (order.status === 'cancelled' && order.payment !== null) ||
      !Array.isArray(order.items) || order.items.length < 1 || order.items.length > 30 ||
      !order.items.every((item) => item && positive(item.productId) && positive(item.quantity) && item.quantity <= 99999) ||
      new Set(order.items.map((item) => item.productId)).size !== order.items.length ||
      typeof order.createdAt !== 'string' || typeof order.updatedAt !== 'string' ||
      !Number.isFinite(Date.parse(order.createdAt)) || !Number.isFinite(Date.parse(order.updatedAt)) ||
      Date.parse(order.createdAt) > Date.parse(order.updatedAt)) {
    throw new Error('El archivo contiene un pedido inválido.');
  }
  return order;
}

async function importOrders() {
  if (!projectId || !source || extra.length) {
    throw new Error('Uso: node firebase/import-orders.mjs <proyecto> <archivo-json>');
  }
  const rows = JSON.parse(await readFile(source, 'utf8'));
  if (!Array.isArray(rows)) throw new Error('El archivo debe contener una lista de pedidos.');
  const orders = rows.map(readOrder);
  if (new Set(orders.map((order) => order.id)).size !== orders.length) {
    throw new Error('El archivo contiene identificadores de pedido duplicados.');
  }

  const db = getFirestore(adminApp(projectId));
  let imported = 0;
  for (const order of orders) {
    const created = await db.runTransaction(async (transaction) => {
      const ref = db.doc(`pedidos/${order.id}`);
      const existing = await transaction.get(ref);
      if (existing.exists) {
        if (existing.get('origin') === 'django') return false;
        throw new Error(`El pedido ${order.id} ya existe en Firestore.`);
      }
      const seller = await transaction.get(db.doc(`personal/${order.sellerUid}`));
      const customer = await transaction.get(db.doc(`clientes/${order.customerId}`));
      const worker = order.workerUid ? await transaction.get(db.doc(`personal/${order.workerUid}`)) : null;
      const paymentRef = order.payment ? db.doc(`cobros/${order.payment.id}`) : null;
      const paymentDocument = paymentRef && await transaction.get(paymentRef);
      const cashier = order.payment && await transaction.get(db.doc(`personal/${order.payment.cashierUid}`));
      if (seller.get('role') !== 'seller' || !seller.get('name') || !customer.get('name') ||
          (worker && (worker.get('role') !== 'warehouse' || !worker.get('name')))) {
        throw new Error(`Vincula primero el cliente y el personal del pedido ${order.id}.`);
      }
      const products = await transaction.getAll(...order.items.map((item) => db.doc(`productos/${item.productId}`)));
      const items = products.map((product, index) => {
        if (!product.get('name') || !product.get('sku')) {
          throw new Error(`Vincula primero todos los productos del pedido ${order.id}.`);
        }
        return {
          productId: order.items[index].productId,
          quantity: order.items[index].quantity,
          name: product.get('name'),
          sku: product.get('sku'),
          locationId: product.get('locationId') ?? null,
        };
      });
      if (order.payment) {
        if (paymentDocument.exists || !['admin', 'seller'].includes(cashier.get('role')) || !cashier.get('name')) {
          throw new Error(`Revisa el cobro y el cajero del pedido ${order.id}.`);
        }
        const { id, method, cashCents, reference, cashierUid, createdAt } = order.payment;
        transaction.create(paymentRef, {
          id, method, cashCents: cashCents ?? null, reference, cashierUid, cashier: cashier.get('name'),
          orderId: order.id, sellerUid: order.sellerUid, customer: customer.get('name'), amountCents: order.totalCents,
          changeCents: cashCents == null ? null : cashCents - order.totalCents,
          status: 'paid', createdAt: Timestamp.fromDate(new Date(createdAt)), voidReason: null, voidAt: null, voidUid: null,
        });
      }
      transaction.create(ref, {
        id: order.id, customerId: order.customerId, customer: customer.get('name'),
        sellerUid: order.sellerUid, seller: seller.get('name'), workerUid: order.workerUid ?? null,
        worker: worker?.get('name') ?? null, status: order.status, totalCents: order.totalCents,
        createdAt: Timestamp.fromDate(new Date(order.createdAt)),
        updatedAt: Timestamp.fromDate(new Date(order.updatedAt)),
        eventId: null, paymentId: order.payment?.id ?? null, origin: 'django', items,
      });
      return true;
    });
    if (created) imported++;
  }
  console.log(`Pedidos importados: ${imported}. Ya registrados: ${orders.length - imported}.`);
}

importOrders().catch((error) => {
  console.error(error.message);
  process.exitCode = 1;
});
