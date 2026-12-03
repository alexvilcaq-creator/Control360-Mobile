import { applicationDefault, initializeApp } from 'firebase-admin/app';

export function adminApp(projectId) {
  const authEmulator = process.env.FIREBASE_AUTH_EMULATOR_HOST;
  const firestoreEmulator = process.env.FIRESTORE_EMULATOR_HOST;
  if (Boolean(authEmulator) !== Boolean(firestoreEmulator) ||
      Boolean(authEmulator) !== projectId.startsWith('demo-')) {
    throw new Error('Para pruebas, usa ambos emuladores y un proyecto con prefijo demo-.');
  }
  return initializeApp(authEmulator ? { projectId } : { projectId, credential: applicationDefault() });
}
