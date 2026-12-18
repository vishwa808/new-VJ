const { initializeTestEnvironment, assertFails, assertSucceeds } = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

const PROJECT_ID = "demo-no-project";
const DATABASE_ID = "(default)";
const ADMIN_EMAIL = "capvishwavs360d@gmail.com";
const STAFF_EMAIL = "rajesh.line1@gmail.com";
const STAFF2_EMAIL = "suresh.line2@gmail.com";
const OTHER_EMAIL = "stranger@gmail.com";
const ROUTE_1 = "Line 1: Central Bazaar & Station Beat";
const ROUTE_2 = "Line 2: South Highway & Market Beat";

let testEnv;

function getAdminDb() {
  return testEnv.authenticatedContext("uid-admin-1", {
    email: ADMIN_EMAIL,
    email_verified: true,
  }).firestore(DATABASE_ID);
}

function getStaff1Db() {
  return testEnv.authenticatedContext("uid-staff-1", {
    email: STAFF_EMAIL,
    email_verified: true,
  }).firestore(DATABASE_ID);
}

function getStaff2Db() {
  return testEnv.authenticatedContext("uid-staff-2", {
    email: STAFF2_EMAIL,
    email_verified: true,
  }).firestore(DATABASE_ID);
}

async function seedAuthorizedEmployees() {
  const adminDb = getAdminDb();
  const now = new Date(Date.now() - 2000);
  await adminDb.collection("authorized_emails").doc(STAFF_EMAIL).set({
    email: STAFF_EMAIL,
    staffId: "USR-STAFF-01",
    displayName: "Rajesh Kumar",
    role: "STAFF",
    route: ROUTE_1,
    isActive: true,
    updatedAt: now,
    updatedAtLong: Date.now() - 2000,
    ownerUid: "uid-admin-1",
  });
  await adminDb.collection("authorized_emails").doc(STAFF2_EMAIL).set({
    email: STAFF2_EMAIL,
    staffId: "USR-STAFF-02",
    displayName: "Suresh Babu",
    role: "STAFF",
    route: ROUTE_2,
    isActive: true,
    updatedAt: now,
    updatedAtLong: Date.now() - 2000,
    ownerUid: "uid-admin-1",
  });
}

before(async () => {
  testEnv = await initializeTestEnvironment({
    projectId: PROJECT_ID,
    firestore: {
      host: "127.0.0.1",
      port: 8085,
      rules: fs.readFileSync("firestore.rules", "utf8"),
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

test("unauthenticated read/write to expenses and daily_closings is denied", async () => {
  const unauth = testEnv.unauthenticatedContext().firestore(DATABASE_ID);
  await assertFails(unauth.collection("expenses").get());
  await assertFails(unauth.collection("daily_closings").get());
  await assertFails(
    unauth.collection("expenses").doc("EXP-001").set({
      expenseId: "EXP-001",
      dateStr: "2026-11-16",
      title: "Diesel Van 1",
      category: "Fuel",
      amount: 1200,
      staffId: "USR-STAFF-01",
      staffName: "Rajesh Kumar",
      route: ROUTE_1,
      paymentMode: "CASH",
      createdAt: new Date(Date.now() - 1000),
    })
  );
});

test("authorized employee can create valid route-scoped expense matching Kotlin payload", async () => {
  await seedAuthorizedEmployees();
  const staff1 = getStaff1Db();
  await assertSucceeds(
    staff1.collection("expenses").doc("EXP-001").set({
      expenseId: "EXP-001",
      dateStr: "2026-11-16",
      title: "Diesel Van 1",
      category: "Fuel",
      amount: 1250.5,
      staffId: "USR-STAFF-01",
      staffName: "Rajesh Kumar",
      route: ROUTE_1,
      paymentMode: "CASH",
      notes: "Morning tank refill",
      createdAt: new Date(Date.now() - 1000),
      createdAtLong: Date.now() - 1000,
      ownerUid: "uid-staff-1",
    })
  );
});

test("expense rejects invalid amount, ghost field, or invalid date format", async () => {
  await seedAuthorizedEmployees();
  const staff1 = getStaff1Db();
  await assertFails(
    staff1.collection("expenses").doc("EXP-BAD-AMT").set({
      expenseId: "EXP-BAD-AMT",
      dateStr: "2026-11-16",
      title: "Negative",
      category: "Fuel",
      amount: -10,
      staffId: "USR-STAFF-01",
      staffName: "Rajesh Kumar",
      route: ROUTE_1,
      paymentMode: "CASH",
      createdAt: new Date(Date.now() - 1000),
    })
  );
  await assertFails(
    staff1.collection("expenses").doc("EXP-GHOST").set({
      expenseId: "EXP-GHOST",
      dateStr: "2026-11-16",
      title: "Ghost",
      category: "Fuel",
      amount: 100,
      staffId: "USR-STAFF-01",
      staffName: "Rajesh Kumar",
      route: ROUTE_1,
      paymentMode: "CASH",
      isVerified: true,
      createdAt: new Date(Date.now() - 1000),
    })
  );
  await assertFails(
    staff1.collection("expenses").doc("EXP-BAD-DATE").set({
      expenseId: "EXP-BAD-DATE",
      dateStr: "16/11/2026",
      title: "Bad Date",
      category: "Fuel",
      amount: 100,
      staffId: "USR-STAFF-01",
      staffName: "Rajesh Kumar",
      route: ROUTE_1,
      paymentMode: "CASH",
      createdAt: new Date(Date.now() - 1000),
    })
  );
});

test("Admin can verify daily_closing and read cross-route orders/payments/expenses while employee cannot self-verify", async () => {
  await seedAuthorizedEmployees();
  const admin = getAdminDb();
  const staff1 = getStaff1Db();
  const closingRefStaff = staff1.collection("daily_closings").doc("VJ-CLS-2026-11-16-FF01");
  const closingRefAdmin = admin.collection("daily_closings").doc("VJ-CLS-2026-11-16-FF01");

  // Staff cannot create a pre-verified closing
  await assertFails(
    staff1.collection("daily_closings").doc("VJ-CLS-FORGED").set({
      closingId: "VJ-CLS-FORGED",
      dateStr: "2026-11-16",
      staffId: "USR-STAFF-01",
      staffName: "Rajesh Kumar",
      route: ROUTE_1,
      totalOrders: 12,
      totalExpectedCash: 15400,
      actualCountedCash: 15400,
      variance: 0,
      isLocked: true,
      handoverStatus: "VERIFIED_LOCKED",
      closedAt: new Date(Date.now() - 1000),
      ownerUid: "uid-staff-1",
    })
  );

  // Staff submits PENDING_ADMIN_HANDOVER closing for their own route
  await assertSucceeds(
    closingRefStaff.set({
      closingId: "VJ-CLS-2026-11-16-FF01",
      dateStr: "2026-11-16",
      staffId: "USR-STAFF-01",
      staffName: "Rajesh Kumar",
      route: ROUTE_1,
      totalOrders: 12,
      totalExpectedCash: 15400,
      actualCountedCash: 15400,
      variance: 0,
      notes: "Sealed",
      isLocked: true,
      handoverStatus: "PENDING_ADMIN_HANDOVER",
      verifiedByAdminId: "",
      verifiedByAdminName: "",
      verifiedAt: 0,
      closedAt: new Date(Date.now() - 1000),
      closedAtLong: Date.now() - 1000,
      ownerUid: "uid-staff-1",
    })
  );

  // Staff CANNOT self-verify their closing to VERIFIED_LOCKED
  await assertFails(
    closingRefStaff.update({
      handoverStatus: "VERIFIED_LOCKED",
      verifiedByAdminId: "USR-STAFF-01",
      verifiedAt: Date.now(),
    })
  );

  // Admin CAN verify two-step handover and inspect all collections across routes
  await assertSucceeds(
    closingRefAdmin.update({
      handoverStatus: "VERIFIED_LOCKED",
      verifiedByAdminId: "USR-ADMIN-01",
      verifiedByAdminName: "Vijay Admin",
      verifiedAt: Date.now(),
    })
  );
  await assertFails(
    closingRefAdmin.update({
      handoverStatus: "BYPASSED_UNVERIFIED",
    })
  );
  await assertSucceeds(admin.collection("orders").get());
  await assertSucceeds(admin.collection("payments").get());
  await assertSucceeds(admin.collection("expenses").get());
  await assertSucceeds(admin.collection("daily_closings").get());
});

test("supplier_inward_purchases is strictly Admin-only (unauth and employees denied)", async () => {
  await seedAuthorizedEmployees();
  const unauth = testEnv.unauthenticatedContext().firestore(DATABASE_ID);
  const staff1 = getStaff1Db();
  const admin = getAdminDb();

  const validPurchase = {
    purchaseId: "PUR-ARO-2001",
    invoiceNumber: "HAPL/DEP/20261116-01",
    supplierId: "SUP-ARO-01",
    supplierName: "Hatsun Agro Product Ltd.",
    invoiceDate: "2026-11-16",
    batchSummary: "BCH-261116-A1, BCH-261116-B2",
    totalCratesOrUnits: 45,
    totalPurchaseCost: 22950,
    receivedByAdminId: "USR-ADMIN-01",
    receivedByAdminName: "Vijay Sharma",
    status: "RECEIVED_AND_STOCKED",
    notes: "Cold chain verified at 3.8C",
    items: [
      {
        productId: "PROD-VJ-MLK-SM500",
        productName: "500ML MILK (Standardized Milk)",
        sku: "VJ-MLK-SM500",
        packSize: "500ML",
        batchNumber: "BCH-261116-A1",
        quantityReceived: 25,
        unitPurchaseCost: 973,
        lineTotalCost: 24325,
      },
    ],
    createdAt: new Date(Date.now() - 1000),
    createdAtLong: Date.now() - 1000,
    ownerUid: "uid-admin-1",
  };

  // Unauthenticated and Staff cannot read or write supplier_inward_purchases
  await assertFails(unauth.collection("supplier_inward_purchases").get());
  await assertFails(staff1.collection("supplier_inward_purchases").get());
  await assertFails(
    staff1.collection("supplier_inward_purchases").doc("PUR-STAFF-BAD").set({
      ...validPurchase,
      purchaseId: "PUR-STAFF-BAD",
      ownerUid: "uid-staff-1",
    })
  );

  // Admin can write, read, and update stock
  await assertSucceeds(admin.collection("supplier_inward_purchases").doc("PUR-ARO-2001").set(validPurchase));
  await assertSucceeds(admin.collection("supplier_inward_purchases").get());
  await assertFails(staff1.collection("supplier_inward_purchases").doc("PUR-ARO-2001").get());
  await assertFails(staff1.collection("supplier_inward_purchases").doc("PUR-ARO-2001").delete());

  await assertSucceeds(
    admin.collection("products").doc("PROD-VJ-MLK-SM500").set({
      productId: "PROD-VJ-MLK-SM500",
      name: "500ML MILK (Standardized Milk)",
      sku: "VJ-MLK-SM500",
      packSize: "500ML",
      trayCount: 28,
      sellingPrice: 1008,
      stockQty: 90,
      lastBatchNumber: "BCH-261116-A1",
    })
  );
});

test("supplier_inward_purchases rejects empty batchSummary, zero quantity, or ghost fields", async () => {
  const admin = getAdminDb();
  await assertFails(
    admin.collection("supplier_inward_purchases").doc("PUR-BAD-BATCH").set({
      purchaseId: "PUR-BAD-BATCH",
      invoiceNumber: "INV-01",
      supplierId: "SUP-01",
      supplierName: "Hatsun",
      invoiceDate: "2026-11-16",
      batchSummary: "",
      totalCratesOrUnits: 10,
      totalPurchaseCost: 5000,
      receivedByAdminId: "USR-ADMIN-01",
      receivedByAdminName: "Vijay",
      status: "RECEIVED_AND_STOCKED",
      items: [{ productId: "PROD-1", batchNumber: "", quantityReceived: 10 }],
      createdAt: new Date(Date.now() - 1000),
    })
  );
  await assertFails(
    admin.collection("supplier_inward_purchases").doc("PUR-ZERO-QTY").set({
      purchaseId: "PUR-ZERO-QTY",
      invoiceNumber: "INV-02",
      supplierId: "SUP-01",
      supplierName: "Hatsun",
      invoiceDate: "2026-11-16",
      batchSummary: "BCH-01",
      totalCratesOrUnits: 0,
      totalPurchaseCost: 0,
      receivedByAdminId: "USR-ADMIN-01",
      receivedByAdminName: "Vijay",
      status: "RECEIVED_AND_STOCKED",
      items: [{ productId: "PROD-1", batchNumber: "BCH-01", quantityReceived: 0 }],
      createdAt: new Date(Date.now() - 1000),
    })
  );
  await assertFails(
    admin.collection("supplier_inward_purchases").doc("PUR-GHOST").set({
      purchaseId: "PUR-GHOST",
      invoiceNumber: "INV-03",
      supplierId: "SUP-01",
      supplierName: "Hatsun",
      invoiceDate: "2026-11-16",
      batchSummary: "BCH-01",
      totalCratesOrUnits: 10,
      totalPurchaseCost: 5000,
      receivedByAdminId: "USR-ADMIN-01",
      receivedByAdminName: "Vijay",
      status: "RECEIVED_AND_STOCKED",
      items: [{ productId: "PROD-1", batchNumber: "BCH-01", quantityReceived: 10 }],
      bypassAudit: true,
      createdAt: new Date(Date.now() - 1000),
    })
  );
});

test("agency_config/google_sheets writes are Admin-only while unauthenticated access is denied", async () => {
  await seedAuthorizedEmployees();
  const unauth = testEnv.unauthenticatedContext().firestore(DATABASE_ID);
  const staff1 = getStaff1Db();
  const admin = getAdminDb();

  await assertFails(unauth.collection("agency_config").doc("google_sheets").get());
  await assertFails(
    staff1.collection("agency_config").doc("google_sheets").set({
      configId: "google_sheets",
      spreadsheetId: "sheet-hijack",
      spreadsheetTitle: "Hijacked Sheet",
      spreadsheetUrl: "https://docs.google.com/spreadsheets/d/sheet-hijack",
      updatedAt: new Date(Date.now() - 1000),
      ownerUid: "uid-staff-1",
    })
  );

  await assertSucceeds(
    admin.collection("agency_config").doc("google_sheets").set({
      configId: "google_sheets",
      spreadsheetId: "sheet-abc-123",
      spreadsheetTitle: "VJ Agency Live Orders",
      spreadsheetUrl: "https://docs.google.com/spreadsheets/d/sheet-abc-123",
      connectedEmail: ADMIN_EMAIL,
      syncedOrderCount: 14,
      driveFolderId: "drive-folder-xyz",
      driveFolderName: "VJ Agency Backups",
      driveFolderUrl: "https://drive.google.com/drive/folders/drive-folder-xyz",
      lastDriveBackupAt: Date.now() - 500,
      lastDriveBackupFile: "vj_agency_backup_20261117.json",
      lastDriveBackupChecksum: "a".repeat(64),
      lastDriveRecordCount: 42,
      autoBackupEnabled: true,
      appVersion: "2.0.0",
      updatedAt: new Date(Date.now() - 1000),
      updatedAtLong: Date.now() - 1000,
      ownerUid: "uid-admin-1",
    })
  );

  await assertFails(
    admin.collection("agency_config").doc("google_sheets").set({
      configId: "google_sheets",
      spreadsheetId: "sheet-abc-123",
      spreadsheetTitle: "VJ Agency Live Orders",
      spreadsheetUrl: "https://docs.google.com/spreadsheets/d/sheet-abc-123",
      lastDriveRecordCount: -5,
      updatedAt: new Date(Date.now() - 1000),
    })
  );
});

test("staff_directory and authorized_emails: Admin registers worker Gmail, worker reads own email only, stranger & spoofed email blocked", async () => {
  const adminDb = getAdminDb();

  await assertSucceeds(
    adminDb.collection("agency_config").doc("admin_registry").set({
      configId: "admin_registry",
      primaryAdminEmail: ADMIN_EMAIL,
      primaryAdminName: "Vijay Sharma",
      updatedAt: new Date(Date.now() - 1000),
      updatedAtLong: Date.now() - 1000,
      ownerUid: "uid-admin-1",
    })
  );

  await assertSucceeds(
    adminDb.collection("staff_directory").doc("USR-STAFF-01").set({
      staffId: "USR-STAFF-01",
      name: "Rajesh Kumar",
      phone: "9826022222",
      route: ROUTE_1,
      role: "STAFF",
      deviceId: "VJ-LINE-01",
      googleEmail: STAFF_EMAIL,
      isActive: true,
      updatedAt: new Date(Date.now() - 1000),
      updatedAtLong: Date.now() - 1000,
      ownerUid: "uid-admin-1",
    })
  );

  await assertSucceeds(
    adminDb.collection("authorized_emails").doc(STAFF_EMAIL).set({
      email: STAFF_EMAIL,
      staffId: "USR-STAFF-01",
      displayName: "Rajesh Kumar",
      role: "STAFF",
      route: ROUTE_1,
      isActive: true,
      updatedAt: new Date(Date.now() - 1000),
      updatedAtLong: Date.now() - 1000,
      ownerUid: "uid-admin-1",
    })
  );

  const staffDb = getStaff1Db();
  await assertSucceeds(staffDb.collection("authorized_emails").doc(STAFF_EMAIL).get());
  await assertSucceeds(
    staffDb.collection("staff_directory").where("googleEmail", "==", STAFF_EMAIL).get()
  );

  await assertFails(staffDb.collection("authorized_emails").get());
  await assertFails(staffDb.collection("staff_directory").get());
  await assertFails(
    staffDb.collection("authorized_emails").doc(STAFF_EMAIL).set({
      email: STAFF_EMAIL,
      staffId: "USR-STAFF-01",
      displayName: "Rajesh Kumar",
      role: "ADMIN",
      route: "HQ",
      isActive: true,
      updatedAt: new Date(Date.now() - 1000),
      ownerUid: "uid-staff-1",
    })
  );

  const spoofedAdminDb = testEnv.authenticatedContext("uid-spoof", {
    email: ADMIN_EMAIL,
    email_verified: false,
  }).firestore(DATABASE_ID);
  await assertFails(spoofedAdminDb.collection("authorized_emails").get());

  const strangerDb = testEnv.authenticatedContext("uid-stranger", {
    email: OTHER_EMAIL,
    email_verified: true,
  }).firestore(DATABASE_ID);
  await assertFails(strangerDb.collection("authorized_emails").doc(STAFF_EMAIL).get());

  await assertSucceeds(adminDb.collection("authorized_emails").doc(STAFF_EMAIL).delete());
  await assertSucceeds(adminDb.collection("staff_directory").doc("USR-STAFF-01").delete());
});

test("route-specific isolation: employees can only read/query/write own route & staff records while Admin has cross-route access", async () => {
  await seedAuthorizedEmployees();
  const adminDb = getAdminDb();
  const staff1Db = getStaff1Db();
  const staff2Db = getStaff2Db();
  const now = new Date(Date.now() - 1500);

  // Staff 1 creates Line 1 shop, order, payment, expense, and daily closing
  await assertSucceeds(
    staff1Db.collection("shops").doc("SHOP-L1-01").set({
      shopId: "SHOP-L1-01",
      name: "Sri Murugan Mart",
      ownerName: "Murugan",
      phone: "9840112233",
      address: "12 Main Rd, Line 1",
      route: ROUTE_1,
      registeredByStaffId: "USR-STAFF-01",
      registeredByStaffName: "Rajesh Kumar",
      createdAt: now,
      createdAtLong: Date.now() - 1500,
      updatedAt: now,
      ownerUid: "uid-staff-1",
    })
  );
  await assertSucceeds(
    staff1Db.collection("orders").doc("ORD-L1-01").set({
      orderId: "ORD-L1-01",
      shopId: "SHOP-L1-01",
      shopName: "Sri Murugan Mart",
      staffId: "USR-STAFF-01",
      staffName: "Rajesh Kumar",
      route: ROUTE_1,
      status: "CONFIRMED",
      totalAmount: 1148,
      totalRetailerMargin: 56,
      paymentMode: "CASH",
      cashReceived: 1148,
      deliveryStatus: "DELIVERED",
      isLocked: true,
      idempotencyKey: "ORD-L1-01",
      createdAt: now,
      updatedAt: now,
      createdAtLong: Date.now() - 1500,
      ownerUid: "uid-staff-1",
      items: [{ productId: "PROD-VJ-MLK-FC500", productName: "500ML MILK (Full Cream)", quantity: 1 }],
    })
  );
  await assertSucceeds(
    staff1Db.collection("payments").doc("PAY-ORD-L1-01").set({
      paymentId: "PAY-ORD-L1-01",
      orderId: "ORD-L1-01",
      shopId: "SHOP-L1-01",
      shopName: "Sri Murugan Mart",
      staffId: "USR-STAFF-01",
      route: ROUTE_1,
      amountCollected: 1148,
      changeReturned: 0,
      collectedAt: now,
      collectedAtLong: Date.now() - 1500,
      ownerUid: "uid-staff-1",
    })
  );
  await assertSucceeds(
    staff1Db.collection("expenses").doc("EXP-L1-01").set({
      expenseId: "EXP-L1-01",
      dateStr: "2026-11-21",
      title: "Line 1 Ice Pack",
      category: "Cold Chain",
      amount: 120,
      staffId: "USR-STAFF-01",
      staffName: "Rajesh Kumar",
      route: ROUTE_1,
      paymentMode: "CASH",
      createdAt: now,
      createdAtLong: Date.now() - 1500,
      ownerUid: "uid-staff-1",
    })
  );
  await assertSucceeds(
    staff1Db.collection("daily_closings").doc("CLS-L1-01").set({
      closingId: "CLS-L1-01",
      dateStr: "2026-11-21",
      staffId: "USR-STAFF-01",
      staffName: "Rajesh Kumar",
      route: ROUTE_1,
      totalOrders: 1,
      totalExpectedCash: 1028,
      actualCountedCash: 1028,
      variance: 0,
      isLocked: true,
      handoverStatus: "PENDING_ADMIN_HANDOVER",
      closedAt: now,
      closedAtLong: Date.now() - 1500,
      ownerUid: "uid-staff-1",
    })
  );

  // Staff 2 creates Line 2 records
  await assertSucceeds(
    staff2Db.collection("shops").doc("SHOP-L2-01").set({
      shopId: "SHOP-L2-01",
      name: "Highway Dairy Point",
      ownerName: "Karthik",
      phone: "9840998877",
      address: "45 Bypass Rd, Line 2",
      route: ROUTE_2,
      registeredByStaffId: "USR-STAFF-02",
      registeredByStaffName: "Suresh Babu",
      createdAt: now,
      createdAtLong: Date.now() - 1500,
      updatedAt: now,
      ownerUid: "uid-staff-2",
    })
  );
  await assertSucceeds(
    staff2Db.collection("orders").doc("ORD-L2-01").set({
      orderId: "ORD-L2-01",
      shopId: "SHOP-L2-01",
      shopName: "Highway Dairy Point",
      staffId: "USR-STAFF-02",
      staffName: "Suresh Babu",
      route: ROUTE_2,
      status: "CONFIRMED",
      totalAmount: 984,
      paymentMode: "CASH",
      cashReceived: 984,
      deliveryStatus: "DELIVERED",
      isLocked: true,
      createdAt: now,
      updatedAt: now,
      ownerUid: "uid-staff-2",
    })
  );

  // Staff 1 CAN query their own route and staffId across all 5 collections
  await assertSucceeds(staff1Db.collection("shops").where("route", "==", ROUTE_1).get());
  await assertSucceeds(staff1Db.collection("orders").where("staffId", "==", "USR-STAFF-01").get());
  await assertSucceeds(staff1Db.collection("orders").where("route", "==", ROUTE_1).get());
  await assertSucceeds(staff1Db.collection("payments").where("staffId", "==", "USR-STAFF-01").get());
  await assertSucceeds(staff1Db.collection("payments").where("route", "==", ROUTE_1).get());
  await assertSucceeds(staff1Db.collection("expenses").where("staffId", "==", "USR-STAFF-01").get());
  await assertSucceeds(staff1Db.collection("daily_closings").where("staffId", "==", "USR-STAFF-01").get());

  // Staff 1 CANNOT perform unscoped collection scans (rules enforce route/staff filter)
  await assertFails(staff1Db.collection("shops").get());
  await assertFails(staff1Db.collection("orders").get());
  await assertFails(staff1Db.collection("payments").get());
  await assertFails(staff1Db.collection("expenses").get());
  await assertFails(staff1Db.collection("daily_closings").get());

  // Staff 1 CANNOT read or query Line 2 / Staff 2 records
  await assertFails(staff1Db.collection("shops").doc("SHOP-L2-01").get());
  await assertFails(staff1Db.collection("shops").where("route", "==", ROUTE_2).get());
  await assertFails(staff1Db.collection("orders").doc("ORD-L2-01").get());
  await assertFails(staff1Db.collection("orders").where("staffId", "==", "USR-STAFF-02").get());
  await assertFails(staff1Db.collection("orders").where("route", "==", ROUTE_2).get());

  // Staff 1 CANNOT forge records under Line 2 / Staff 2
  await assertFails(
    staff1Db.collection("shops").doc("SHOP-FORGED-L2").set({
      shopId: "SHOP-FORGED-L2",
      name: "Forged Shop",
      phone: "9840000001",
      route: ROUTE_2,
      registeredByStaffId: "USR-STAFF-01",
      createdAt: now,
      ownerUid: "uid-staff-1",
    })
  );
  await assertFails(
    staff1Db.collection("orders").doc("ORD-FORGED-L2").set({
      orderId: "ORD-FORGED-L2",
      shopId: "SHOP-L2-01",
      staffId: "USR-STAFF-02",
      route: ROUTE_2,
      totalAmount: 500,
      createdAt: now,
      ownerUid: "uid-staff-1",
    })
  );

  // Admin HAS full cross-route access across all collections for history monitoring
  await assertSucceeds(adminDb.collection("shops").get());
  await assertSucceeds(adminDb.collection("orders").get());
  await assertSucceeds(adminDb.collection("payments").get());
  await assertSucceeds(adminDb.collection("expenses").get());
  await assertSucceeds(adminDb.collection("daily_closings").get());

  // Role-based deletes: Staff denied, Admin allowed
  await assertFails(staff1Db.collection("orders").doc("ORD-L1-01").delete());
  await assertFails(staff1Db.collection("shops").doc("SHOP-L1-01").delete());
  await assertFails(staff1Db.collection("payments").doc("PAY-ORD-L1-01").delete());
  await assertSucceeds(adminDb.collection("orders").doc("ORD-L1-01").delete());
  await assertSucceeds(adminDb.collection("shops").doc("SHOP-L1-01").delete());
  await assertSucceeds(adminDb.collection("payments").doc("PAY-ORD-L1-01").delete());
});

test("products enforce Admin-only create/edit/delete while allowing authorized Staff order stock deduction", async () => {
  await seedAuthorizedEmployees();
  const adminDb = getAdminDb();
  const staffDb = getStaff1Db();
  const strangerDb = testEnv.authenticatedContext("uid-stranger", {
    email: OTHER_EMAIL,
    email_verified: true,
  }).firestore(DATABASE_ID);

  const productRefAdmin = adminDb.collection("products").doc("PROD-VJ-BML-180");
  const productRefStaff = staffDb.collection("products").doc("PROD-VJ-BML-180");
  const productRefStranger = strangerDb.collection("products").doc("PROD-VJ-BML-180");

  await assertSucceeds(
    productRefAdmin.set({
      productId: "PROD-VJ-BML-180",
      name: "180ML Butter Milk",
      sku: "VJ-BML-180",
      category: "Buttermilk",
      unit: "180ML • Tray of 61",
      packSize: "180ML",
      trayCount: 61,
      sellingPrice: 488,
      mrp: 610,
      purchaseCost: 449.57,
      stockQty: 50,
      updatedAt: new Date(Date.now() - 1000),
      updatedAtMillis: Date.now() - 1000,
      ownerUid: "uid-admin-1",
    })
  );

  // Invalid trayCount <= 0 fails even for Admin
  await assertFails(
    adminDb.collection("products").doc("PROD-BAD-TRAY").set({
      productId: "PROD-BAD-TRAY",
      name: "Zero Tray Product",
      packSize: "100ML",
      trayCount: 0,
      sellingPrice: 100,
      stockQty: 10,
    })
  );

  // Staff CANNOT create, delete, or edit product metadata
  await assertFails(
    staffDb.collection("products").doc("PROD-STAFF-NEW").set({
      productId: "PROD-STAFF-NEW",
      name: "Unauthorized Staff Product",
      packSize: "500ML",
      trayCount: 28,
      sellingPrice: 1000,
      stockQty: 10,
      ownerUid: "uid-staff-1",
    })
  );
  await assertFails(productRefStaff.delete());
  await assertFails(productRefStaff.update({ name: "Hacked Name" }));
  await assertFails(productRefStaff.update({ sellingPrice: 1 }));
  await assertFails(productRefStaff.update({ mrp: 1 }));
  await assertFails(productRefStaff.update({ purchaseCost: 1 }));
  await assertFails(productRefStaff.update({ category: "Milk" }));
  await assertFails(productRefStaff.update({ packSize: "250ML" }));
  await assertFails(productRefStaff.update({ trayCount: 20 }));

  // Unauthorized stranger CANNOT deduct stock either
  await assertFails(
    productRefStranger.update({
      stockQty: 40,
      lastOrderDeductionId: "ORD-BAD",
      ownerUid: "uid-stranger",
    })
  );

  // Authorized Staff CAN perform order checkout stock deduction on stock-only keys
  await assertSucceeds(
    productRefStaff.update({
      stockQty: 48,
      lastOrderDeductionId: "ORD-2001",
      updatedAt: new Date(Date.now() - 500),
      updatedAtMillis: Date.now() - 500,
      ownerUid: "uid-staff-1",
    })
  );

  // Admin CAN update packSize, trayCount, pricing, and delete the product
  await assertSucceeds(
    productRefAdmin.update({
      packSize: "200ML",
      trayCount: 50,
      sellingPrice: 450,
      updatedAt: new Date(Date.now() - 200),
      updatedAtMillis: Date.now() - 200,
      ownerUid: "uid-admin-1",
    })
  );
  await assertSucceeds(productRefAdmin.delete());
});

test("users collection enforces role ('admin'|'employee'), active toggle immediate block, and Admin-only management", async () => {
  await seedAuthorizedEmployees();
  const adminDb = getAdminDb();
  const staff1Db = getStaff1Db();
  const staff2Db = getStaff2Db();
  const now = new Date(Date.now() - 1000);

  // Admin creates employee profile in /users with required fields: name, email, phone, role, active
  await assertSucceeds(
    adminDb.collection("users").doc(STAFF_EMAIL).set({
      userId: STAFF_EMAIL,
      staffId: "USR-STAFF-01",
      name: "Rajesh Kumar",
      email: STAFF_EMAIL,
      phone: "9826022222",
      role: "employee",
      active: true,
      route: ROUTE_1,
      deviceId: "VJ-LINE-01",
      updatedAt: now,
      updatedAtLong: Date.now() - 1000,
      ownerUid: "uid-admin-1",
    })
  );

  // Invalid role value rejected
  await assertFails(
    adminDb.collection("users").doc(STAFF2_EMAIL).set({
      userId: STAFF2_EMAIL,
      staffId: "USR-STAFF-02",
      name: "Suresh",
      email: STAFF2_EMAIL,
      phone: "9826033333",
      role: "superadmin",
      active: true,
      updatedAt: now,
      ownerUid: "uid-admin-1",
    })
  );

  // Employee can read own /users profile but CANNOT read other employees or write /users
  await assertSucceeds(staff1Db.collection("users").doc(STAFF_EMAIL).get());
  await assertFails(staff2Db.collection("users").doc(STAFF_EMAIL).get());
  await assertFails(staff1Db.collection("users").get());
  await assertFails(
    staff1Db.collection("users").doc(STAFF_EMAIL).update({
      role: "admin",
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Active employee can create a tagged order and daily closing with denomination breakdown
  await assertSucceeds(
    staff1Db.collection("orders").doc("ORD-TAGGED-01").set({
      orderId: "ORD-TAGGED-01",
      shopId: "SHOP-L1-01",
      shopName: "Sri Murugan Stores",
      staffId: "USR-STAFF-01",
      staffName: "Rajesh Kumar",
      employeeId: "USR-STAFF-01",
      employeeName: "Rajesh Kumar",
      route: ROUTE_1,
      status: "CONFIRMED",
      totalAmount: 1500,
      cashReceived: 1000,
      balanceAmount: 500,
      paidStatus: "PARTIAL",
      paymentMode: "CASH",
      deliveryStatus: "DELIVERED",
      createdAt: now,
      updatedAt: now,
      ownerUid: "uid-staff-1",
      items: [],
    })
  );

  await assertSucceeds(
    staff1Db.collection("daily_closings").doc("CLS-DENOM-01").set({
      closingId: "CLS-DENOM-01",
      dateStr: "2026-11-22",
      staffId: "USR-STAFF-01",
      staffName: "Rajesh Kumar",
      employeeId: "USR-STAFF-01",
      employeeName: "Rajesh Kumar",
      route: ROUTE_1,
      totalOrders: 5,
      totalExpectedCash: 4350,
      actualCountedCash: 4350,
      count500: 6,
      count200: 4,
      count100: 4,
      count50: 2,
      count20: 2,
      count10: 1,
      countCoins: 0,
      variance: 0,
      isLocked: true,
      handoverStatus: "PENDING_ADMIN_HANDOVER",
      closedAt: now,
      closedAtLong: Date.now() - 1000,
      ownerUid: "uid-staff-1",
    })
  );

  // Admin toggles active = false on employee's /users document
  await assertSucceeds(
    adminDb.collection("users").doc(STAFF_EMAIL).update({
      active: false,
      updatedAt: new Date(Date.now() - 200),
      updatedAtLong: Date.now() - 200,
      ownerUid: "uid-admin-1",
    })
  );

  // Immediately blocked across ALL operational collections even before authorized_emails is touched!
  await assertFails(
    staff1Db.collection("orders").where("staffId", "==", "USR-STAFF-01").get()
  );
  await assertFails(
    staff1Db.collection("orders").doc("ORD-BLOCKED-02").set({
      orderId: "ORD-BLOCKED-02",
      shopId: "SHOP-L1-01",
      staffId: "USR-STAFF-01",
      staffName: "Rajesh Kumar",
      route: ROUTE_1,
      totalAmount: 500,
      createdAt: now,
      ownerUid: "uid-staff-1",
    })
  );
  await assertFails(
    staff1Db.collection("shops").where("route", "==", ROUTE_1).get()
  );
  await assertFails(
    staff1Db.collection("daily_closings").where("staffId", "==", "USR-STAFF-01").get()
  );
  await assertFails(
    staff1Db.collection("payments").where("staffId", "==", "USR-STAFF-01").get()
  );

  // Admin can still read everything across all routes and list /users
  await assertSucceeds(adminDb.collection("users").get());
  await assertSucceeds(adminDb.collection("orders").get());
  await assertSucceeds(adminDb.collection("daily_closings").get());
});

test("cash_collections enforce route/staff isolation and Admin cross-route visibility", async () => {
  await seedAuthorizedEmployees();
  const adminDb = getAdminDb();
  const staff1Db = getStaff1Db();
  const staff2Db = getStaff2Db();
  const now = new Date(Date.now() - 1000);

  // Employee creates cash collection on own route
  await assertSucceeds(
    staff1Db.collection("cash_collections").doc("COL-001").set({
      collectionId: "COL-001",
      receiptNumber: "RCPT-001",
      shopId: "SHOP-L1-01",
      shopName: "Sri Murugan Mart",
      route: ROUTE_1,
      staffId: "USR-STAFF-01",
      staffName: "Rajesh Kumar",
      amountCollected: 2500,
      paymentMode: "CASH",
      collectedFromPerson: "Murugan",
      notes: "Morning recovery",
      count500: 5,
      count200: 0,
      count100: 0,
      count50: 0,
      count20: 0,
      count10: 0,
      countCoins: 0,
      collectionDate: "2026-12-02",
      collectedAt: now,
      collectedAtLong: Date.now() - 1000,
      ownerUid: "uid-staff-1",
    })
  );

  // Staff 2 cannot read or forge Staff 1 collection
  await assertFails(staff2Db.collection("cash_collections").doc("COL-001").get());
  await assertFails(
    staff2Db.collection("cash_collections").doc("COL-FORGED").set({
      collectionId: "COL-FORGED",
      shopId: "SHOP-L1-01",
      route: ROUTE_1,
      staffId: "USR-STAFF-01",
      amountCollected: 500,
      paymentMode: "CASH",
      collectionDate: "2026-12-02",
      collectedAt: now,
      ownerUid: "uid-staff-2",
    })
  );

  // Staff 1 queries own collections; Admin reads all
  await assertSucceeds(staff1Db.collection("cash_collections").where("staffId", "==", "USR-STAFF-01").get());
  await assertFails(staff1Db.collection("cash_collections").get());
  await assertSucceeds(adminDb.collection("cash_collections").get());
  await assertSucceeds(adminDb.collection("cash_collections").doc("COL-001").delete());
});

test("van_dispatches and van_inventory allow Admin dispatch and Employee live stock deduction on own van only", async () => {
  await seedAuthorizedEmployees();
  const adminDb = getAdminDb();
  const staff1Db = getStaff1Db();
  const staff2Db = getStaff2Db();
  const now = new Date(Date.now() - 1000);

  // Admin creates van dispatch and allocates van inventory
  await assertSucceeds(
    adminDb.collection("van_dispatches").doc("DISP-001").set({
      dispatchId: "DISP-001",
      dispatchDate: "2026-12-02",
      staffId: "USR-STAFF-01",
      staffName: "Rajesh Kumar",
      route: ROUTE_1,
      totalTrays: 12,
      totalPieces: 0,
      dispatchedByAdminId: "USR-ADMIN-01",
      dispatchedByAdminName: "Vijay Sharma",
      status: "ACTIVE_ROUTE",
      notes: "Morning load",
      items: [
        {
          productId: "PROD-VJ-MLK-FC500",
          productName: "500ML MILK (Full Cream)",
          trayQuantity: 12,
          pieceQuantity: 0,
        },
      ],
      dispatchedAt: now,
      timestampLong: Date.now() - 1000,
      updatedAt: now,
      ownerUid: "uid-admin-1",
    })
  );

  const vanEntryId = "USR-STAFF-01__PROD-VJ-MLK-FC500";
  await assertSucceeds(
    adminDb.collection("van_inventory").doc(vanEntryId).set({
      entryId: vanEntryId,
      staffId: "USR-STAFF-01",
      productId: "PROD-VJ-MLK-FC500",
      productName: "500ML MILK (Full Cream)",
      route: ROUTE_1,
      trayStock: 12,
      pieceStock: 0,
      updatedAt: now,
      updatedAtLong: Date.now() - 1000,
      ownerUid: "uid-admin-1",
    })
  );

  // Employee cannot create van_dispatches
  await assertFails(
    staff1Db.collection("van_dispatches").doc("DISP-STAFF-BAD").set({
      dispatchId: "DISP-STAFF-BAD",
      dispatchDate: "2026-12-02",
      staffId: "USR-STAFF-01",
      staffName: "Rajesh Kumar",
      route: ROUTE_1,
      totalTrays: 5,
      totalPieces: 0,
      dispatchedByAdminId: "USR-STAFF-01",
      dispatchedByAdminName: "Rajesh Kumar",
      status: "ACTIVE_ROUTE",
      items: [{ productId: "PROD-VJ-MLK-FC500", trayQuantity: 5, pieceQuantity: 0 }],
      dispatchedAt: now,
      ownerUid: "uid-staff-1",
    })
  );

  // Staff 1 reads own dispatches & inventory; deducts own van inventory on order delivery
  await assertSucceeds(staff1Db.collection("van_dispatches").where("staffId", "==", "USR-STAFF-01").get());
  await assertSucceeds(staff1Db.collection("van_inventory").where("staffId", "==", "USR-STAFF-01").get());
  await assertSucceeds(
    staff1Db.collection("van_inventory").doc(vanEntryId).set({
      entryId: vanEntryId,
      staffId: "USR-STAFF-01",
      productId: "PROD-VJ-MLK-FC500",
      productName: "500ML MILK (Full Cream)",
      route: ROUTE_1,
      trayStock: 10,
      pieceStock: 0,
      updatedAt: new Date(Date.now() - 500),
      updatedAtLong: Date.now() - 500,
      ownerUid: "uid-staff-1",
    })
  );

  // Staff 2 cannot read or modify Staff 1 van inventory
  await assertFails(staff2Db.collection("van_inventory").doc(vanEntryId).get());
  await assertFails(
    staff2Db.collection("van_inventory").doc(vanEntryId).update({
      trayStock: 0,
      updatedAt: new Date(Date.now() - 200),
      ownerUid: "uid-staff-2",
    })
  );
});

test("return_replacements enforce zero-cash Staff request and Admin-only approval", async () => {
  await seedAuthorizedEmployees();
  const adminDb = getAdminDb();
  const staff1Db = getStaff1Db();
  const staff2Db = getStaff2Db();
  const now = new Date(Date.now() - 1000);

  // Staff cannot create pre-approved or non-zero cash replacement
  await assertFails(
    staff1Db.collection("return_replacements").doc("REP-BAD-CASH").set({
      replacementId: "REP-BAD-CASH",
      originalOrderId: "ORD-L1-01",
      shopId: "SHOP-L1-01",
      shopName: "Sri Murugan Mart",
      productId: "PROD-VJ-MLK-FC500",
      productName: "500ML MILK (Full Cream)",
      quantity: 1,
      reason: "Leaked pouch",
      status: "PENDING_APPROVAL",
      requestedByStaffId: "USR-STAFF-01",
      requestedByStaffName: "Rajesh Kumar",
      route: ROUTE_1,
      additionalCashGenerated: 50,
      stockAdjusted: false,
      createdAt: now,
      ownerUid: "uid-staff-1",
    })
  );

  await assertSucceeds(
    staff1Db.collection("return_replacements").doc("REP-001").set({
      replacementId: "REP-001",
      originalOrderId: "ORD-L1-01",
      shopId: "SHOP-L1-01",
      shopName: "Sri Murugan Mart",
      productId: "PROD-VJ-MLK-FC500",
      productName: "500ML MILK (Full Cream)",
      quantity: 1,
      reason: "Cold chain leak",
      status: "PENDING_APPROVAL",
      requestedByStaffId: "USR-STAFF-01",
      requestedByStaffName: "Rajesh Kumar",
      route: ROUTE_1,
      additionalCashGenerated: 0,
      stockAdjusted: false,
      createdAt: now,
      createdAtLong: Date.now() - 1000,
      updatedAt: now,
      ownerUid: "uid-staff-1",
    })
  );

  // Staff cannot self-approve; Staff 2 cannot read
  await assertFails(staff1Db.collection("return_replacements").doc("REP-001").update({ status: "APPROVED" }));
  await assertFails(staff2Db.collection("return_replacements").doc("REP-001").get());

  // Admin can read all and approve
  await assertSucceeds(adminDb.collection("return_replacements").get());
  await assertSucceeds(
    adminDb.collection("return_replacements").doc("REP-001").update({
      status: "APPROVED",
      approvedByAdmin: "Vijay Sharma",
      stockAdjusted: true,
      updatedAt: new Date(Date.now() - 500),
      ownerUid: "uid-admin-1",
    })
  );
});

test("arokya_categories allow authenticated read and Admin-only writes", async () => {
  await seedAuthorizedEmployees();
  const adminDb = getAdminDb();
  const staff1Db = getStaff1Db();
  const unauthDb = testEnv.unauthenticatedContext().firestore(DATABASE_ID);
  const now = new Date(Date.now() - 1000);

  await assertSucceeds(
    adminDb.collection("arokya_categories").doc("CAT-VJ-MILK").set({
      categoryId: "CAT-VJ-MILK",
      name: "Milk",
      startingPrice: 972,
      priceRange: "₹972 - ₹1,148 / tray",
      imageUrl: "",
      description: "Fresh Arokya Milk",
      productCount: 4,
      displayOrder: 1,
      isAvailable: true,
      updatedAt: now,
      updatedAtMillis: Date.now() - 1000,
      ownerUid: "uid-admin-1",
    })
  );

  await assertSucceeds(staff1Db.collection("arokya_categories").get());
  await assertFails(unauthDb.collection("arokya_categories").get());
  await assertFails(
    staff1Db.collection("arokya_categories").doc("CAT-HACK").set({
      categoryId: "CAT-HACK",
      name: "Hacked",
      startingPrice: 0,
      productCount: 0,
      displayOrder: 9,
      isAvailable: true,
      updatedAt: now,
      ownerUid: "uid-staff-1",
    })
  );
  await assertSucceeds(adminDb.collection("arokya_categories").doc("CAT-VJ-MILK").delete());
});

test("arokya_suppliers enforce active Admin/Staff reads, Admin-only writes, and stranger block", async () => {
  await seedAuthorizedEmployees();
  const adminDb = getAdminDb();
  const staff1Db = getStaff1Db();
  const strangerDb = testEnv.authenticatedContext("uid-stranger", {
    email: OTHER_EMAIL,
    email_verified: true,
  }).firestore(DATABASE_ID);
  const now = new Date(Date.now() - 1000);

  const validSupplier = {
    supplierId: "SUP-ARO-01",
    name: "Hatsun Agro Product Ltd.",
    supplierCode: "HAPL-01",
    contactPerson: "Senthil",
    phone: "9842100001",
    plantLocation: "Madurai Cold Hub",
    gstin: "33AAACH1234A1Z5",
    email: "dispatch@hap.in",
    outstandingCreditBalance: 0,
    paymentTerms: "15 Days Net Credit",
    isActive: true,
    updatedAt: now,
    updatedAtMillis: Date.now() - 1000,
    ownerUid: "uid-admin-1",
  };

  await assertSucceeds(adminDb.collection("arokya_suppliers").doc("SUP-ARO-01").set(validSupplier));
  await assertSucceeds(staff1Db.collection("arokya_suppliers").get());
  await assertFails(strangerDb.collection("arokya_suppliers").get());
  await assertFails(
    staff1Db.collection("arokya_suppliers").doc("SUP-STAFF-BAD").set({
      ...validSupplier,
      supplierId: "SUP-STAFF-BAD",
      ownerUid: "uid-staff-1",
    })
  );
  await assertSucceeds(adminDb.collection("arokya_suppliers").doc("SUP-ARO-01").delete());
});

test("customer_orders allow Admin & active Staff read/create/update, Admin-only delete, and deny strangers", async () => {
  await seedAuthorizedEmployees();
  const adminDb = getAdminDb();
  const staff1Db = getStaff1Db();
  const strangerDb = testEnv.authenticatedContext("uid-stranger", {
    email: OTHER_EMAIL,
    email_verified: true,
  }).firestore(DATABASE_ID);
  const now = new Date(Date.now() - 1000);

  const validCustOrder = {
    orderId: "CO-1",
    localId: 1,
    customerName: "Sri Murugan Mart",
    productName: "500ML MILK (Full Cream)",
    productQuantity: 5,
    orderDate: Date.now() - 500,
    status: "PENDING",
    notes: "Morning drop",
    updatedAt: now,
    updatedAtLong: Date.now() - 500,
    ownerUid: "uid-staff-1",
  };

  await assertSucceeds(staff1Db.collection("customer_orders").doc("CO-1").set(validCustOrder));
  await assertSucceeds(adminDb.collection("customer_orders").get());
  await assertFails(strangerDb.collection("customer_orders").get());
  await assertSucceeds(
    staff1Db.collection("customer_orders").doc("CO-1").update({
      status: "CONFIRMED",
      updatedAt: new Date(Date.now() - 200),
      updatedAtLong: Date.now() - 200,
    })
  );
  await assertFails(staff1Db.collection("customer_orders").doc("CO-1").delete());
  await assertSucceeds(adminDb.collection("customer_orders").doc("CO-1").delete());
});

test("orders accept customerType, totalPurchaseCost, and netProfit fields while products block stranger reads", async () => {
  await seedAuthorizedEmployees();
  const adminDb = getAdminDb();
  const staff1Db = getStaff1Db();
  const strangerDb = testEnv.authenticatedContext("uid-stranger", {
    email: OTHER_EMAIL,
    email_verified: true,
  }).firestore(DATABASE_ID);
  const now = new Date(Date.now() - 1000);

  await assertSucceeds(
    adminDb.collection("products").doc("PROD-TEST-PROFIT").set({
      productId: "PROD-TEST-PROFIT",
      name: "500ML MILK (Full Cream)",
      packSize: "500ML",
      trayCount: 28,
      sellingPrice: 1148,
      mrp: 1204,
      purchaseCost: 1106,
      stockQty: 40,
      updatedAt: now,
      ownerUid: "uid-admin-1",
    })
  );
  await assertFails(strangerDb.collection("products").get());
  await assertFails(strangerDb.collection("arokya_categories").get());

  await assertSucceeds(
    staff1Db.collection("orders").doc("ORD-PROFIT-01").set({
      orderId: "ORD-PROFIT-01",
      shopId: "SHOP-L1-01",
      shopName: "Sri Murugan Mart",
      staffId: "USR-STAFF-01",
      staffName: "Rajesh Kumar",
      route: ROUTE_1,
      status: "CONFIRMED",
      totalAmount: 1148,
      customerType: "RETAILER",
      totalPurchaseCost: 1106,
      netProfit: 42,
      totalRetailerMargin: 56,
      paymentMode: "CASH",
      cashReceived: 1148,
      deliveryStatus: "DELIVERED",
      createdAt: now,
      updatedAt: now,
      ownerUid: "uid-staff-1",
      items: [{ productId: "PROD-TEST-PROFIT", productName: "500ML MILK (Full Cream)", quantity: 1 }],
    })
  );
});

test("SECURITY REGRESSION: unauthenticated access denied across all 18 collections", async () => {
  const unauth = testEnv.unauthenticatedContext().firestore(DATABASE_ID);
  const collections = [
    "orders",
    "products",
    "payments",
    "shops",
    "expenses",
    "daily_closings",
    "supplier_inward_purchases",
    "agency_config",
    "staff_directory",
    "authorized_emails",
    "users",
    "cash_collections",
    "van_dispatches",
    "van_inventory",
    "return_replacements",
    "arokya_categories",
    "arokya_suppliers",
    "customer_orders",
  ];
  for (const col of collections) {
    await assertFails(unauth.collection(col).get());
    await assertFails(unauth.collection(col).doc("UNAUTH-DOC-1").get());
  }
});

test("SECURITY REGRESSION: stranger cannot hijack fresh DB via admin_registry, authorized_emails, users, or staff_directory", async () => {
  const now = new Date(Date.now() - 1000);
  const attackerDb = testEnv.authenticatedContext("uid-attacker", {
    email: OTHER_EMAIL,
    email_verified: true,
  }).firestore(DATABASE_ID);

  // admin_registry does NOT exist yet on a fresh DB — attacker MUST be denied everywhere
  await assertFails(
    attackerDb.collection("agency_config").doc("admin_registry").set({
      configId: "admin_registry",
      primaryAdminEmail: OTHER_EMAIL,
      primaryAdminName: "Attacker",
      updatedAt: now,
      ownerUid: "uid-attacker",
    })
  );
  await assertFails(
    attackerDb.collection("authorized_emails").doc(OTHER_EMAIL).set({
      email: OTHER_EMAIL,
      staffId: "USR-HACK-01",
      displayName: "Attacker Admin",
      role: "ADMIN",
      route: "HQ",
      isActive: true,
      updatedAt: now,
      ownerUid: "uid-attacker",
    })
  );
  await assertFails(
    attackerDb.collection("users").doc(OTHER_EMAIL).set({
      userId: OTHER_EMAIL,
      staffId: "USR-HACK-01",
      name: "Attacker Admin",
      email: OTHER_EMAIL,
      phone: "9999999999",
      role: "admin",
      active: true,
      updatedAt: now,
      ownerUid: "uid-attacker",
    })
  );
  await assertFails(
    attackerDb.collection("staff_directory").doc("USR-HACK-01").set({
      staffId: "USR-HACK-01",
      name: "Attacker",
      phone: "9999999999",
      route: "HQ",
      role: "ADMIN",
      deviceId: "HACK-DEV",
      googleEmail: OTHER_EMAIL,
      isActive: true,
      updatedAt: now,
      ownerUid: "uid-attacker",
    })
  );
  await assertFails(attackerDb.collection("agency_config").doc("admin_registry").get());

  // Designated bootstrap Admin CAN initialize admin_registry with own email, but cannot reassign primaryAdminEmail
  const adminDb = getAdminDb();
  await assertFails(
    adminDb.collection("agency_config").doc("admin_registry").set({
      configId: "admin_registry",
      primaryAdminEmail: OTHER_EMAIL,
      primaryAdminName: "Wrong Owner",
      updatedAt: now,
      ownerUid: "uid-admin-1",
    })
  );
  await assertSucceeds(
    adminDb.collection("agency_config").doc("admin_registry").set({
      configId: "admin_registry",
      primaryAdminEmail: ADMIN_EMAIL,
      primaryAdminName: "Vijay Sharma",
      updatedAt: now,
      updatedAtLong: Date.now() - 1000,
      ownerUid: "uid-admin-1",
    })
  );

  // primaryAdminEmail is immutable once created, and admin_registry cannot be deleted
  await assertFails(
    adminDb.collection("agency_config").doc("admin_registry").update({
      primaryAdminEmail: OTHER_EMAIL,
      updatedAt: new Date(Date.now() - 500),
    })
  );
  await assertFails(adminDb.collection("agency_config").doc("admin_registry").delete());
});

test("SECURITY REGRESSION: Admin deactivation in either users or authorized_emails blocks all Admin paths including google_sheets.connectedEmail", async () => {
  const adminDb = getAdminDb();
  const now = new Date(Date.now() - 1000);
  const SECONDARY_ADMIN_EMAIL = "ops.admin2@gmail.com";
  const secondaryAdminDb = testEnv.authenticatedContext("uid-admin-2", {
    email: SECONDARY_ADMIN_EMAIL,
    email_verified: true,
  }).firestore(DATABASE_ID);

  // Link secondary admin as workspace connectedEmail and in both authorized_emails and users
  await assertSucceeds(
    adminDb.collection("agency_config").doc("google_sheets").set({
      configId: "google_sheets",
      spreadsheetId: "sheet-123",
      spreadsheetTitle: "VJ Agency Ledger",
      spreadsheetUrl: "https://docs.google.com/spreadsheets/d/sheet-123",
      connectedEmail: SECONDARY_ADMIN_EMAIL,
      sheetWebhookUrl: "https://script.google.com/macros/s/example/exec",
      updatedAt: now,
      ownerUid: "uid-admin-1",
    })
  );
  await assertSucceeds(
    adminDb.collection("authorized_emails").doc(SECONDARY_ADMIN_EMAIL).set({
      email: SECONDARY_ADMIN_EMAIL,
      staffId: "USR-ADMIN-02",
      displayName: "Ops Admin",
      role: "ADMIN",
      route: "HQ",
      isActive: true,
      updatedAt: now,
      ownerUid: "uid-admin-1",
    })
  );
  await assertSucceeds(
    adminDb.collection("users").doc(SECONDARY_ADMIN_EMAIL).set({
      userId: SECONDARY_ADMIN_EMAIL,
      staffId: "USR-ADMIN-02",
      name: "Ops Admin",
      email: SECONDARY_ADMIN_EMAIL,
      phone: "9840000002",
      role: "admin",
      active: true,
      updatedAt: now,
      ownerUid: "uid-admin-1",
    })
  );

  // Active secondary admin CAN read cross-route orders and products
  await assertSucceeds(secondaryAdminDb.collection("orders").get());
  await assertSucceeds(secondaryAdminDb.collection("products").get());

  // Case 1: Deactivate in users ONLY (authorized_emails.isActive stays true AND connectedEmail still matches!)
  await assertSucceeds(
    adminDb.collection("users").doc(SECONDARY_ADMIN_EMAIL).update({
      active: false,
      updatedAt: new Date(Date.now() - 500),
    })
  );
  await assertFails(secondaryAdminDb.collection("orders").get());
  await assertFails(secondaryAdminDb.collection("products").get());
  await assertFails(secondaryAdminDb.collection("authorized_emails").get());
  await assertFails(secondaryAdminDb.collection("staff_directory").get());

  // Reactivate users, then Case 2: Deactivate in authorized_emails ONLY (users.active stays true!)
  await assertSucceeds(
    adminDb.collection("users").doc(SECONDARY_ADMIN_EMAIL).update({
      active: true,
      updatedAt: new Date(Date.now() - 400),
    })
  );
  await assertSucceeds(secondaryAdminDb.collection("orders").get());
  await assertSucceeds(
    adminDb.collection("authorized_emails").doc(SECONDARY_ADMIN_EMAIL).update({
      isActive: false,
      updatedAt: new Date(Date.now() - 300),
    })
  );
  await assertFails(secondaryAdminDb.collection("orders").get());
  await assertFails(secondaryAdminDb.collection("products").get());
  await assertFails(secondaryAdminDb.collection("users").get());

  // Case 3: A non-Admin email in agency_config/google_sheets.connectedEmail MUST NOT gain Admin rights
  await assertSucceeds(
    adminDb.collection("agency_config").doc("google_sheets").update({
      connectedEmail: OTHER_EMAIL,
      updatedAt: new Date(Date.now() - 200),
    })
  );
  const sheetEmailStranger = testEnv.authenticatedContext("uid-sheet-stranger", {
    email: OTHER_EMAIL,
    email_verified: true,
  }).firestore(DATABASE_ID);
  await assertFails(sheetEmailStranger.collection("orders").get());
  await assertFails(sheetEmailStranger.collection("products").get());
  await assertFails(sheetEmailStranger.collection("users").get());
});

test("SECURITY REGRESSION: Employee deactivation in authorized_emails blocks access even if users.active == true", async () => {
  await seedAuthorizedEmployees();
  const adminDb = getAdminDb();
  const staff1Db = getStaff1Db();
  const now = new Date(Date.now() - 1000);

  await assertSucceeds(
    adminDb.collection("users").doc(STAFF_EMAIL).set({
      userId: STAFF_EMAIL,
      staffId: "USR-STAFF-01",
      name: "Rajesh Kumar",
      email: STAFF_EMAIL,
      phone: "9826022222",
      role: "employee",
      active: true,
      route: ROUTE_1,
      updatedAt: now,
      ownerUid: "uid-admin-1",
    })
  );

  // Active employee can read products and own route orders
  await assertSucceeds(staff1Db.collection("products").get());
  await assertSucceeds(staff1Db.collection("orders").where("staffId", "==", "USR-STAFF-01").get());

  // Deactivate in authorized_emails ONLY while users.active remains true
  await assertSucceeds(
    adminDb.collection("authorized_emails").doc(STAFF_EMAIL).update({
      isActive: false,
      updatedAt: new Date(Date.now() - 500),
    })
  );

  await assertFails(staff1Db.collection("products").get());
  await assertFails(staff1Db.collection("orders").where("staffId", "==", "USR-STAFF-01").get());
  await assertFails(staff1Db.collection("shops").where("route", "==", ROUTE_1).get());
  await assertFails(staff1Db.collection("customer_orders").get());
});

test("SECURITY REGRESSION: products employee update blocks stock inflation, spoofed ownerUid, missing deductionId, and protected catalog edits", async () => {
  await seedAuthorizedEmployees();
  const adminDb = getAdminDb();
  const staff1Db = getStaff1Db();
  const now = new Date(Date.now() - 1000);

  const prodRefAdmin = adminDb.collection("products").doc("PROD-VJ-CURD-500");
  const prodRefStaff = staff1Db.collection("products").doc("PROD-VJ-CURD-500");

  await assertSucceeds(
    prodRefAdmin.set({
      productId: "PROD-VJ-CURD-500",
      name: "500ML CURD",
      sku: "VJ-CRD-500",
      category: "Curd",
      packSize: "500ML",
      trayCount: 24,
      sellingPrice: 900,
      mrp: 960,
      purchaseCost: 850,
      stockQty: 30,
      updatedAt: now,
      updatedAtMillis: Date.now() - 1000,
      ownerUid: "uid-admin-1",
    })
  );

  // Employee CANNOT inflate stockQty (30 -> 50)
  await assertFails(
    prodRefStaff.update({
      stockQty: 50,
      lastOrderDeductionId: "ORD-INFLATE-01",
      updatedAt: new Date(Date.now() - 500),
      updatedAtMillis: Date.now() - 500,
      ownerUid: "uid-staff-1",
    })
  );

  // Employee CANNOT omit lastOrderDeductionId
  await assertFails(
    prodRefStaff.update({
      stockQty: 28,
      updatedAt: new Date(Date.now() - 500),
      updatedAtMillis: Date.now() - 500,
    })
  );

  // Employee CANNOT spoof another user's ownerUid
  await assertFails(
    prodRefStaff.update({
      stockQty: 28,
      lastOrderDeductionId: "ORD-SPOOF-UID",
      updatedAt: new Date(Date.now() - 500),
      updatedAtMillis: Date.now() - 500,
      ownerUid: "uid-staff-2",
    })
  );

  // Employee CANNOT alter protected fields alongside stock deduction
  await assertFails(
    prodRefStaff.update({
      stockQty: 28,
      lastOrderDeductionId: "ORD-PRICE-TAMPER",
      sellingPrice: 1,
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Legitimate order stock deduction (with variants and own uid) SUCCEEDS
  await assertSucceeds(
    prodRefStaff.update({
      stockQty: 27,
      lastOrderDeductionId: "ORD-REAL-3001",
      variants: [{ id: "VAR-1", stockQty: 27 }],
      updatedAt: new Date(Date.now() - 400),
      updatedAtMillis: Date.now() - 400,
      ownerUid: "uid-staff-1",
    })
  );
});

test("SECURITY REGRESSION: customer_orders enforce owner-scoped employee updates, immutable orderId/localId/orderDate, and IN_TRANSIT status", async () => {
  await seedAuthorizedEmployees();
  const adminDb = getAdminDb();
  const staff1Db = getStaff1Db();
  const staff2Db = getStaff2Db();
  const now = new Date(Date.now() - 1000);
  const orderDate = Date.now() - 2000;

  await assertSucceeds(
    staff1Db.collection("customer_orders").doc("CO-101").set({
      orderId: "CO-101",
      localId: 101,
      customerName: "Anand Store",
      productName: "500ML MILK (Full Cream)",
      productQuantity: 4,
      orderDate,
      status: "PENDING",
      notes: "Morning delivery",
      updatedAt: now,
      updatedAtLong: Date.now() - 1000,
      ownerUid: "uid-staff-1",
    })
  );

  // Staff 2 can read the shared register, but CANNOT overwrite Staff 1's order
  await assertSucceeds(staff2Db.collection("customer_orders").get());
  await assertFails(
    staff2Db.collection("customer_orders").doc("CO-101").update({
      status: "CANCELLED",
      updatedAt: new Date(Date.now() - 500),
      ownerUid: "uid-staff-2",
    })
  );

  // Staff 1 CAN advance their own order to IN_TRANSIT
  await assertSucceeds(
    staff1Db.collection("customer_orders").doc("CO-101").update({
      status: "IN_TRANSIT",
      updatedAt: new Date(Date.now() - 400),
      updatedAtLong: Date.now() - 400,
    })
  );

  // Staff 1 CANNOT mutate localId or orderDate on existing order
  await assertFails(
    staff1Db.collection("customer_orders").doc("CO-101").update({
      localId: 999,
      updatedAt: new Date(Date.now() - 300),
    })
  );

  // Admin CAN update and delete any customer order
  await assertSucceeds(
    adminDb.collection("customer_orders").doc("CO-101").update({
      status: "DELIVERED",
      updatedAt: new Date(Date.now() - 200),
    })
  );
  await assertSucceeds(adminDb.collection("customer_orders").doc("CO-101").delete());
});

test("SECURITY REGRESSION: daily_closings prevent post-submission financial tampering and block all employee edits after VERIFIED_LOCKED", async () => {
  await seedAuthorizedEmployees();
  const adminDb = getAdminDb();
  const staff1Db = getStaff1Db();
  const now = new Date(Date.now() - 1500);
  const closingStaffRef = staff1Db.collection("daily_closings").doc("VJ-CLS-2026-12-17-FF01");
  const closingAdminRef = adminDb.collection("daily_closings").doc("VJ-CLS-2026-12-17-FF01");

  // Staff cannot create unlocked or pre-verified closing
  await assertFails(
    staff1Db.collection("daily_closings").doc("VJ-CLS-UNLOCKED").set({
      closingId: "VJ-CLS-UNLOCKED",
      dateStr: "2026-12-17",
      staffId: "USR-STAFF-01",
      staffName: "Rajesh Kumar",
      route: ROUTE_1,
      totalOrders: 5,
      totalExpectedCash: 5000,
      actualCountedCash: 5000,
      variance: 0,
      isLocked: false,
      handoverStatus: "PENDING_ADMIN_HANDOVER",
      closedAt: now,
      ownerUid: "uid-staff-1",
    })
  );

  await assertSucceeds(
    closingStaffRef.set({
      closingId: "VJ-CLS-2026-12-17-FF01",
      dateStr: "2026-12-17",
      staffId: "USR-STAFF-01",
      staffName: "Rajesh Kumar",
      employeeId: "USR-STAFF-01",
      employeeName: "Rajesh Kumar",
      route: ROUTE_1,
      totalOrders: 10,
      totalExpectedCash: 10000,
      actualCountedCash: 9800,
      count500: 19,
      count200: 1,
      count100: 1,
      count50: 0,
      count20: 0,
      count10: 0,
      countCoins: 0,
      variance: -200,
      notes: "Short ₹200 pending shop coin return",
      isLocked: true,
      handoverStatus: "PENDING_ADMIN_HANDOVER",
      verifiedByAdminId: "",
      verifiedByAdminName: "",
      verifiedAt: 0,
      closedAt: now,
      closedAtLong: Date.now() - 1500,
      ownerUid: "uid-staff-1",
    })
  );

  // While PENDING_ADMIN_HANDOVER: employee CANNOT alter financial figures or unlock
  await assertFails(
    closingStaffRef.update({
      actualCountedCash: 10000,
      variance: 0,
    })
  );
  await assertFails(
    closingStaffRef.update({
      isLocked: false,
    })
  );

  // Idempotent outbox replay / notes update while PENDING_ADMIN_HANDOVER SUCCEEDS
  await assertSucceeds(
    closingStaffRef.update({
      employeeId: "USR-STAFF-01",
      employeeName: "Rajesh Kumar",
      actualCountedCash: 9800,
      variance: -200,
      count500: 19,
      count200: 1,
      count100: 1,
      count50: 0,
      count20: 0,
      count10: 0,
      countCoins: 0,
      isLocked: true,
      handoverStatus: "PENDING_ADMIN_HANDOVER",
      verifiedByAdminId: "",
      verifiedByAdminName: "",
      verifiedAt: 0,
      notes: "Updated remark: shop coin due tomorrow",
    })
  );

  // Admin verifies handover -> VERIFIED_LOCKED
  await assertSucceeds(
    closingAdminRef.update({
      handoverStatus: "VERIFIED_LOCKED",
      verifiedByAdminId: "USR-ADMIN-01",
      verifiedByAdminName: "Vijay Sharma",
      verifiedAt: Date.now(),
    })
  );

  // Once VERIFIED_LOCKED, employee CANNOT modify ANY field (even notes!)
  await assertFails(
    closingStaffRef.update({
      notes: "Post-verification edit attempt",
    })
  );
});

test("SECURITY REGRESSION: agency_config/app_release allows active Admin/Staff read and blocks stranger read or client-side arbitrary write", async () => {
  await seedAuthorizedEmployees();
  const adminDb = getAdminDb();
  const staff1Db = getStaff1Db();
  const strangerDb = testEnv.authenticatedContext("uid-stranger", {
    email: OTHER_EMAIL,
    email_verified: true,
  }).firestore(DATABASE_ID);

  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    await ctx.firestore(DATABASE_ID).collection("agency_config").doc("app_release").set({
      latestVersionCode: 42,
      latestVersionName: "2.4.2",
      apkDownloadUrl: "https://example.com/vj-agency-2.4.2.apk",
      releaseNotes: "Sync fix",
      forceUpdate: false,
    });
  });

  await assertSucceeds(adminDb.collection("agency_config").doc("app_release").get());
  await assertSucceeds(staff1Db.collection("agency_config").doc("app_release").get());
  await assertFails(strangerDb.collection("agency_config").doc("app_release").get());

  // Arbitrary client write to app_release without valid spreadsheet config fields is denied
  await assertFails(
    adminDb.collection("agency_config").doc("app_release").set({
      latestVersionCode: 999,
      apkDownloadUrl: "https://evil.example/app.apk",
    })
  );
});

test("SECURITY REGRESSION: customer_orders support Admin staff assignment, assigned staff delivery updates, and block unassigned or forged edits", async () => {
  await seedAuthorizedEmployees();
  const adminDb = getAdminDb();
  const staff1Db = getStaff1Db();
  const staff2Db = getStaff2Db();
  const now = new Date(Date.now() - 1000);
  const orderDate = Date.now() - 2000;
  const assignedDocId = "CO-884c2b5d-6f1e-4b78-9d2a-112233445566";

  // Employee CANNOT assign a newly created order to a different employee
  await assertFails(
    staff1Db.collection("customer_orders").doc("CO-FORGE-ASSIGN").set({
      orderId: "CO-FORGE-ASSIGN",
      localId: 1,
      customerName: "Forged Assign Shop",
      productName: "500ML MILK (Full Cream)",
      productQuantity: 3,
      orderDate,
      status: "PENDING",
      assignedStaffId: "USR-STAFF-02",
      assignedStaffName: "Suresh",
      updatedAt: now,
      updatedAtLong: Date.now() - 1000,
      ownerUid: "uid-staff-1",
    })
  );

  // Admin creates an order assigned to Staff 1 (USR-STAFF-01)
  await assertSucceeds(
    adminDb.collection("customer_orders").doc(assignedDocId).set({
      orderId: assignedDocId,
      localId: 1,
      customerName: "Lakshmi Super Market",
      productName: "500ML CURD",
      productQuantity: 10,
      orderDate,
      status: "CONFIRMED",
      notes: "Before 7 AM",
      createdByStaffId: "USR-ADMIN-01",
      assignedStaffId: "USR-STAFF-01",
      assignedStaffName: "Rajesh Kumar",
      updatedAt: now,
      updatedAtLong: Date.now() - 1000,
      ownerUid: "uid-admin",
    })
  );

  // Unassigned Staff 2 CANNOT update delivery status
  await assertFails(
    staff2Db.collection("customer_orders").doc(assignedDocId).update({
      status: "DELIVERED",
      updatedAt: new Date(Date.now() - 500),
      updatedAtLong: Date.now() - 500,
    })
  );

  // Assigned Staff 1 CANNOT tamper with quantity or reassign the order
  await assertFails(
    staff1Db.collection("customer_orders").doc(assignedDocId).update({
      productQuantity: 99,
      updatedAt: new Date(Date.now() - 500),
      updatedAtLong: Date.now() - 500,
    })
  );
  await assertFails(
    staff1Db.collection("customer_orders").doc(assignedDocId).update({
      assignedStaffId: "USR-STAFF-02",
      updatedAt: new Date(Date.now() - 500),
      updatedAtLong: Date.now() - 500,
    })
  );

  // Assigned Staff 1 CAN advance delivery status and update delivery notes while keeping ownerUid intact
  await assertSucceeds(
    staff1Db.collection("customer_orders").doc(assignedDocId).update({
      status: "DELIVERED",
      notes: "Handed over to store owner",
      updatedAt: new Date(Date.now() - 300),
      updatedAtLong: Date.now() - 300,
    })
  );
});

test("SECURITY REGRESSION: sync_probes allows verified Admin/Staff self-only read/write and blocks cross-UID, unverified, list, or delete", async () => {
  await seedAuthorizedEmployees();
  const adminDb = getAdminDb();
  const staff1Db = getStaff1Db();
  const staff2Db = getStaff2Db();
  const unverifiedStaffDb = testEnv.authenticatedContext("uid-unverified", {
    email: STAFF_EMAIL,
    email_verified: false,
  }).firestore(DATABASE_ID);
  const strangerDb = testEnv.authenticatedContext("uid-stranger", {
    email: OTHER_EMAIL,
    email_verified: true,
  }).firestore(DATABASE_ID);

  // Admin can write & read own sync_probes/{uid-admin-1}
  await assertSucceeds(
    adminDb.collection("sync_probes").doc("uid-admin-1").set({
      probeUid: "uid-admin-1",
      email: ADMIN_EMAIL,
      role: "ADMIN",
      checkedAt: new Date(Date.now() - 200),
      checkedAtMs: Date.now() - 200,
    })
  );
  await assertSucceeds(adminDb.collection("sync_probes").doc("uid-admin-1").get());

  // Staff 1 can write & read own sync_probes/{uid-staff-1}
  await assertSucceeds(
    staff1Db.collection("sync_probes").doc("uid-staff-1").set({
      probeUid: "uid-staff-1",
      email: STAFF_EMAIL,
      role: "EMPLOYEE",
      checkedAt: new Date(Date.now() - 100),
      checkedAtMs: Date.now() - 100,
    })
  );
  await assertSucceeds(staff1Db.collection("sync_probes").doc("uid-staff-1").get());

  // Cross-UID read/write is blocked even for Admin or another Staff
  await assertFails(adminDb.collection("sync_probes").doc("uid-staff-1").get());
  await assertFails(staff2Db.collection("sync_probes").doc("uid-staff-1").get());
  await assertFails(
    staff2Db.collection("sync_probes").doc("uid-staff-1").set({
      probeUid: "uid-staff-1",
      email: STAFF2_EMAIL,
      role: "EMPLOYEE",
      checkedAt: new Date(Date.now() - 50),
      checkedAtMs: Date.now() - 50,
    })
  );

  // Unverified email, unauthorized stranger, collection list, and delete are all denied
  await assertFails(
    unverifiedStaffDb.collection("sync_probes").doc("uid-unverified").set({
      probeUid: "uid-unverified",
      email: STAFF_EMAIL,
      role: "EMPLOYEE",
      checkedAt: new Date(Date.now() - 50),
      checkedAtMs: Date.now() - 50,
    })
  );
  await assertFails(
    strangerDb.collection("sync_probes").doc("uid-stranger").set({
      probeUid: "uid-stranger",
      email: OTHER_EMAIL,
      role: "ADMIN",
      checkedAt: new Date(Date.now() - 50),
      checkedAtMs: Date.now() - 50,
    })
  );
  await assertFails(adminDb.collection("sync_probes").get());
  await assertFails(adminDb.collection("sync_probes").doc("uid-admin-1").delete());
});

