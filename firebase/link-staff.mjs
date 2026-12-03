import { getAuth } from 'firebase-admin/auth';
import { getFirestore } from 'firebase-admin/firestore';
import { adminApp } from './admin-app.mjs';

const [projectId, uid, role, name, ...extra] = process.argv.slice(2);

async function link() {
  if (!projectId || !uid || uid.includes('/') || !['seller', 'warehouse'].includes(role) ||
      !name?.trim() || name.trim().length > 160 || extra.length) {
    throw new Error('Uso: node firebase/link-staff.mjs <proyecto> <uid> <seller|warehouse> "<nombre>"');
  }
  const app = adminApp(projectId);
  const db = getFirestore(app);
  const account = await getAuth(app).getUser(uid);
  if (!account.email || account.disabled) {
    throw new Error('La cuenta debe existir en Authentication y tener un correo activo.');
  }
  const ref = db.doc(`personal/${account.uid}`);
  const linked = await db.runTransaction(async (transaction) => {
    const current = await transaction.get(ref);
    if (current.exists) {
      if (current.get('role') === role && current.get('email') === account.email && current.get('name') === name.trim()) return false;
      throw new Error('Ese UID ya tiene un perfil asignado.');
    }
    transaction.create(ref, { name: name.trim(), email: account.email, role, active: true });
    return true;
  });
  console.log(linked ? 'Cuenta de personal vinculada.' : 'La cuenta ya estaba vinculada.');
}

link().catch((error) => {
  console.error(error.message);
  process.exitCode = 1;
});
