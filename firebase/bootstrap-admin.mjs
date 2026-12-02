import { applicationDefault, initializeApp } from 'firebase-admin/app';
import { getAuth } from 'firebase-admin/auth';
import { FieldValue, getFirestore } from 'firebase-admin/firestore';

const [projectId, uid, ...extra] = process.argv.slice(2);
const authEmulator = process.env.FIREBASE_AUTH_EMULATOR_HOST;
const firestoreEmulator = process.env.FIRESTORE_EMULATOR_HOST;

async function bootstrap() {
  if (!projectId || !uid || extra.length || uid.includes('/')) {
    throw new Error('Uso: node firebase/bootstrap-admin.mjs <id-proyecto> <uid-admin>');
  }
  if (Boolean(authEmulator) !== Boolean(firestoreEmulator) ||
      Boolean(authEmulator) !== projectId.startsWith('demo-')) {
    throw new Error('Para pruebas, usa ambos emuladores y un proyecto con prefijo demo-.');
  }

  const app = initializeApp(authEmulator ? { projectId } : { projectId, credential: applicationDefault() });
  const db = getFirestore(app);
  const user = await getAuth(app).getUser(uid);
  if (!user.email || user.disabled) {
    throw new Error('El administrador inicial necesita una cuenta activa con correo en Authentication.');
  }

  const personal = db.collection('personal');
  const profile = personal.doc(uid);
  const bootstrapRecord = db.doc('_vendia/bootstrap');

  const created = await db.runTransaction(async (transaction) => {
    const record = await transaction.get(bootstrapRecord);
    const current = await transaction.get(profile);
    if (record.exists) {
      if (record.get('uid') === uid && current.get('role') === 'admin' && current.get('active') === true) {
        return false;
      }
      throw new Error('La cuenta administradora inicial ya fue registrada.');
    }
    const admins = await transaction.get(personal.where('role', '==', 'admin').limit(1));
    if (!admins.empty || current.exists) {
      throw new Error('Ya existe un administrador o el UID solicitado tiene un perfil asignado.');
    }
    transaction.create(profile, {
      name: user.displayName || user.email,
      email: user.email,
      role: 'admin',
      active: true,
    });
    transaction.create(bootstrapRecord, { uid, createdAt: FieldValue.serverTimestamp() });
    return true;
  });
  console.log(created ? 'Administrador inicial registrado.' : 'El administrador inicial ya estaba registrado.');
}

bootstrap().catch((error) => {
  console.error(error.message);
  process.exitCode = 1;
});
