// HU11 · Reglas de asistencia e incidencias. Ejecutar con el emulador igual que rules.test.mjs.
import { readFile } from 'node:fs/promises';
import { before, after, beforeEach, test } from 'node:test';
import { initializeTestEnvironment, assertFails, assertSucceeds } from '@firebase/rules-unit-testing';
import { doc, setDoc, getDoc, updateDoc, getDocs, collection, query, where, serverTimestamp, Timestamp } from 'firebase/firestore';
let env;
const profile = (uid, role) => ({ uid, email: `${uid}@example.com`, nombre: uid, rol: role, activo: true, createdAt: Timestamp.now(), updatedAt: Timestamp.now() });
const client = uid => env.authenticatedContext(uid, { email: `${uid}@example.com`, email_verified: true }).firestore();
const day = '2026-12-08';
const mark = (uid, patch = {}) => ({ uid, nombre: uid, fecha: day, ingreso: Timestamp.now(), estado: 'PUNTUAL', minutosTarde: 0,
  lastOperation: crypto.randomUUID(), createdAt: serverTimestamp(), updatedAt: serverTimestamp(), ...patch });
const incident = (id, patch = {}) => ({ empleadoUid: 'sales', empleadoNombre: 'sales', fecha: day, tipo: 'FALTA', descripcion: 'No asistió sin aviso',
  evidencia: '', registradoPor: 'hr', lastOperation: id, createdAt: serverTimestamp(), ...patch });
before(async () => {
  env = await initializeTestEnvironment({ projectId: 'demo-siderurgica-hu11', firestore: { host: '127.0.0.1', port: 8080, rules: await readFile('../firestore.rules', 'utf8') } });
});
after(async () => { await env?.cleanup(); });
beforeEach(async () => {
  await env.clearFirestore();
  await env.withSecurityRulesDisabled(async ctx => {
    for (const [uid, role] of [['admin', 'ADMIN'], ['sales', 'VENTAS'], ['warehouse', 'ALMACEN'], ['hr', 'RRHH'], ['pending', 'PENDIENTE']])
      await setDoc(doc(ctx.firestore(), 'usuarios', uid), profile(uid, role));
  });
});
test('each employee marks only their own check-in, once, never from the future', async () => {
  await assertSucceeds(setDoc(doc(client('sales'), 'asistencias_v2', `sales_${day}`), mark('sales')));
  await assertFails(setDoc(doc(client('sales'), 'asistencias_v2', `warehouse_${day}`), mark('warehouse')));
  await assertFails(setDoc(doc(client('pending'), 'asistencias_v2', `pending_${day}`), mark('pending')));
  await assertFails(setDoc(doc(client('warehouse'), 'asistencias_v2', `warehouse_${day}`), mark('warehouse', { ingreso: Timestamp.fromMillis(Date.now() + 3600_000) })));
  await assertFails(setDoc(doc(client('warehouse'), 'asistencias_v2', `warehouse_${day}`), mark('warehouse', { estado: 'PUNTUAL', minutosTarde: 12 })));
  await assertSucceeds(setDoc(doc(client('hr'), 'asistencias_v2', `hr_${day}`), mark('hr', { estado: 'TARDANZA', minutosTarde: 3 })));
});
test('check-out is added once by the owner and cannot change the check-in', async () => {
  await assertSucceeds(setDoc(doc(client('sales'), 'asistencias_v2', `sales_${day}`), mark('sales')));
  const ref = id => doc(client(id), 'asistencias_v2', `sales_${day}`);
  await assertFails(updateDoc(ref('warehouse'), { salida: Timestamp.now(), lastOperation: crypto.randomUUID(), updatedAt: serverTimestamp() }));
  await assertFails(updateDoc(ref('sales'), { ingreso: Timestamp.now(), lastOperation: crypto.randomUUID(), updatedAt: serverTimestamp() }));
  await assertSucceeds(updateDoc(ref('sales'), { salida: Timestamp.now(), lastOperation: crypto.randomUUID(), updatedAt: serverTimestamp() }));
  await assertFails(updateDoc(ref('sales'), { salida: Timestamp.now(), lastOperation: crypto.randomUUID(), updatedAt: serverTimestamp() }));
});
test('employees read only their own attendance; HR and admin read everyone', async () => {
  await assertSucceeds(setDoc(doc(client('sales'), 'asistencias_v2', `sales_${day}`), mark('sales')));
  await assertSucceeds(getDoc(doc(client('sales'), 'asistencias_v2', `sales_${day}`)));
  await assertSucceeds(getDoc(doc(client('sales'), 'asistencias_v2', `sales_2026-12-09`)));
  await assertFails(getDoc(doc(client('warehouse'), 'asistencias_v2', `sales_${day}`)));
  await assertSucceeds(getDocs(query(collection(client('warehouse'), 'asistencias_v2'), where('uid', '==', 'warehouse'))));
  await assertFails(getDocs(collection(client('warehouse'), 'asistencias_v2')));
  await assertSucceeds(getDocs(collection(client('hr'), 'asistencias_v2')));
  await assertSucceeds(getDocs(collection(client('hr'), 'usuarios')));
  await assertFails(getDocs(collection(client('sales'), 'usuarios')));
});
test('only HR and admin register incidents; the employee can read theirs', async () => {
  const id = crypto.randomUUID();
  await assertFails(setDoc(doc(client('sales'), 'incidencias_v2', id), incident(id, { registradoPor: 'sales' })));
  await assertFails(setDoc(doc(client('hr'), 'incidencias_v2', id), incident(id, { tipo: 'VACACIONES' })));
  await assertFails(setDoc(doc(client('hr'), 'incidencias_v2', id), incident(id, { empleadoUid: 'nobody' })));
  await assertFails(setDoc(doc(client('hr'), 'incidencias_v2', id), incident(id, { registradoPor: 'admin' })));
  await assertSucceeds(setDoc(doc(client('hr'), 'incidencias_v2', id), incident(id, { evidencia: 'Certificado médico 123' })));
  await assertSucceeds(getDoc(doc(client('sales'), 'incidencias_v2', id)));
  await assertFails(getDoc(doc(client('warehouse'), 'incidencias_v2', id)));
  await assertFails(updateDoc(doc(client('hr'), 'incidencias_v2', id), { tipo: 'PERMISO' }));
});
test('HR can write the operation audit for attendance actions', async () => {
  const id = crypto.randomUUID();
  await assertSucceeds(setDoc(doc(client('hr'), 'operaciones_v2', id), { owner: 'hr', action: 'INCIDENT_CREATE', target: 'sales', payload: '{}', createdAt: serverTimestamp() }));
  await assertFails(setDoc(doc(client('pending'), 'operaciones_v2', crypto.randomUUID()), { owner: 'pending', action: 'ATTENDANCE_IN', target: 'x', payload: '{}', createdAt: serverTimestamp() }));
});
