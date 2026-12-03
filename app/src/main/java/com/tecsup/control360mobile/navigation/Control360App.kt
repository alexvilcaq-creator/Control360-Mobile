package com.tecsup.control360mobile.navigation

import android.net.Uri
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavHostController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.tecsup.control360mobile.AppGraph
import com.tecsup.control360mobile.R
import com.tecsup.control360mobile.data.local.Settings
import com.tecsup.control360mobile.data.local.WorkSiteGeocoder
import com.tecsup.control360mobile.data.repository.Access
import com.tecsup.control360mobile.data.repository.FirebaseOperations
import com.tecsup.control360mobile.data.repository.FirebaseProfile
import com.tecsup.control360mobile.domain.AssistantLink
import com.tecsup.control360mobile.domain.Control360Repository
import com.tecsup.control360mobile.domain.OrderStatus
import com.tecsup.control360mobile.domain.RecentKind
import com.tecsup.control360mobile.domain.Role
import com.tecsup.control360mobile.domain.Session
import com.tecsup.control360mobile.ui.components.*
import com.tecsup.control360mobile.ui.screens.*
import com.tecsup.control360mobile.ui.theme.*
import com.tecsup.control360mobile.viewmodel.*

private object Route {
    const val WELCOME = "welcome"
    const val LOGIN = "login"
    const val SERVER = "server"
    const val DASHBOARD = "dashboard"
    const val ORDERS = "orders"
    const val NEW_ORDER = "new-order"
    const val RESERVATIONS = "reservations"
    const val NEW_PRODUCT = "new-product"
    const val EDIT_PRODUCT = "edit-product/{id}"
    const val STAFF = "staff"
    const val STAFF_SHIFT = "staff/shift/{uid}"
    const val CATALOG_SETTINGS = "catalog-settings"
    const val STOCK_HISTORY = "stock-history/{id}"
    const val CUSTOMERS = "customers"
    const val REPORTS = "reports"
    const val INVENTORY = "inventory"
    const val ATTENDANCE = "attendance"
    const val ASSISTANT = "assistant"
    const val ORDER = "order/{id}"
    const val PRODUCT = "product/{id}"
    const val SCANNER = "scanner"
    const val INBOX = "inbox"
    const val PROFILE = "profile"
    const val SETTINGS = "settings"
    const val WORK_SITES = "work-sites"
    const val WAREHOUSE_MAP = "warehouse-map"
    const val WAREHOUSE_MAP_LOCATION = "$WAREHOUSE_MAP?location={location}&label={label}"
    const val PAYMENTS = "payments"
    const val INCIDENTS = "incidents"
    const val INCIDENT_LIST = "incidents?product={product}"
    const val ASSIGNED_ORDERS = "assigned-orders"
    const val ORDER_LIST = "orders?status={status}"
    const val INVENTORY_LIST = "inventory?low={low}"

    fun order(id: Long) = "order/$id"
    fun editProduct(id: Long) = "edit-product/$id"
    fun product(id: Long) = "product/$id"
    fun stockHistory(id: Long) = "stock-history/$id"
    fun shift(uid: String) = "staff/shift/${Uri.encode(uid)}"
    fun orders(status: OrderStatus) = "orders?status=${status.code}"
    fun inventoryAlerts() = "inventory?low=true"
    fun incidents(productId: Long) = "incidents?product=$productId"
    fun warehouseMap(locationId: Long?, label: String? = null): String {
        val arguments = buildList {
            if (locationId != null && locationId > 0L) add("location=$locationId")
            if (!label.isNullOrBlank()) add("label=${Uri.encode(label)}")
        }
        return if (arguments.isEmpty()) WAREHOUSE_MAP else "$WAREHOUSE_MAP?${arguments.joinToString("&")}"
    }
}

private enum class MainTab(val route: String, val label: String, val icon: Int) {
    HOME(Route.DASHBOARD, "Inicio", R.drawable.ic_home),
    ORDERS(Route.ORDERS, "Pedidos", R.drawable.ic_orders),
    INVENTORY(Route.INVENTORY, "Inventario", R.drawable.ic_inventory),
    ASSISTANT(Route.ASSISTANT, "IA", R.drawable.ic_ai),
    STAFF(Route.STAFF, "Cuentas", R.drawable.ic_person),
    SALES(Route.ORDERS, "Ventas", R.drawable.ic_orders),
    PAYMENTS(Route.PAYMENTS, "Cobros", R.drawable.ic_receipt),
    CATALOG(Route.INVENTORY, "Catálogo", R.drawable.ic_inventory),
    MY_SHIFT(Route.ATTENDANCE, "Mi jornada", R.drawable.ic_attendance),
    PREPARATION(Route.ORDERS, "Preparación", R.drawable.ic_package),
    INCIDENTS(Route.INCIDENTS, "Incidencias", R.drawable.ic_warning),
}

private fun Session.tabs() = when (account.role) {
    Role.ADMIN -> listOf(MainTab.HOME, MainTab.ORDERS, MainTab.INVENTORY,
        MainTab.STAFF, MainTab.ASSISTANT)
    Role.SELLER -> listOf(MainTab.HOME, MainTab.SALES, MainTab.PAYMENTS, MainTab.CATALOG, MainTab.MY_SHIFT)
    Role.WAREHOUSE -> listOf(MainTab.HOME, MainTab.PREPARATION, MainTab.INVENTORY, MainTab.INCIDENTS, MainTab.MY_SHIFT)
}

@Composable
internal fun Control360App(graph: AppGraph, openInbox: Boolean, consumeInbox: () -> Unit) {
    val model: AppViewModel = viewModel { AppViewModel(graph) }
    val access by model.access.collectAsStateWithLifecycle()
    val settings by model.settings.collectAsStateWithLifecycle()
    val form by model.form.collectAsStateWithLifecycle()

    when (val state = access) {
        Access.Checking -> SplashScreen()
        is Access.SignedOut -> PublicNavigation(state, settings, form, model)
        is Access.Active -> key(state.session) {
            OperationsNavigation(graph, state.session, settings, model::logout, openInbox, consumeInbox)
        }
        is Access.FirebaseActive -> key(state.profile) {
            LaunchedEffect(state.profile) { graph.sessions.watchFirebase(state.profile) }
            OperationsNavigation(graph, state.session, settings, model::logout, openInbox, consumeInbox, state.profile)
        }
    }
}

@Composable
private fun PublicNavigation(access: Access.SignedOut, settings: Settings, form: FormStatus, model: AppViewModel) {
    val nav = rememberNavController()
    val current by nav.currentBackStackEntryAsState()
    val firebaseMode = model.firebaseAvailable
    val recovery by model.recovery.collectAsStateWithLifecycle()
    val goBack: () -> Unit = {
        model.clearError()
        nav.popBackStack()
    }

    @Composable
    fun AccessForm() {
        LoginScreen(
            settings, form, if (firebaseMode) model::loginFirebase else model::login,
            { model.clearError(); nav.navigate(Route.SERVER) { launchSingleTop = true } },
            recovery, model::resetPassword, model::clearRecovery,
            notice = access.message,
            retrySession = { model.restore() }.takeIf { access.retry },
            firebase = firebaseMode,
        )
    }

    Scaffold(
        containerColor = Navy,
        topBar = {
            if (current?.destination?.route == Route.SERVER) {
                Header("Configuración", onBack = goBack)
            }
        },
    ) { padding ->
        NavHost(
            nav, Route.LOGIN, Modifier.padding(padding).imePadding(),
            enterTransition = { fadeIn(tween(220)) + slideInVertically(tween(220)) { it / 26 } },
            exitTransition = { fadeOut(tween(150)) },
        ) {
            composable(Route.LOGIN) { AccessForm() }
            // The previous start destination may still exist in a saved back stack.
            composable(Route.WELCOME) { AccessForm() }
            composable(Route.SERVER) {
                if (firebaseMode) {
                    LaunchedEffect(nav) {
                        nav.navigate(Route.LOGIN) { popUpTo(Route.SERVER) { inclusive = true }; launchSingleTop = true }
                    }
                } else {
                    ServerScreen(settings, form, { url, ai ->
                        model.configure(url, ai) { nav.popBackStack() }
                    })
                }
            }
        }
    }
}

@Composable
private fun OperationsNavigation(
    graph: AppGraph,
    session: Session,
    settings: Settings,
    logout: () -> Unit,
    openInbox: Boolean,
    consumeInbox: () -> Unit,
    firebaseProfile: FirebaseProfile? = null,
) {
    val nav = rememberNavController()
    val repository = remember(session) { graph.repository(session) }
    val firebase = repository as? FirebaseOperations
    val role = session.account.role
    val tabs = remember(session) { session.tabs() }
    val entry by nav.currentBackStackEntryAsState()
    val route = entry?.destination?.route?.substringBefore('?') ?: Route.DASHBOARD
    val tabRoute = when {
        route == Route.ASSIGNED_ORDERS -> Route.ORDERS
        route == Route.INCIDENTS && (entry?.arguments?.getLong("product") ?: 0) > 0 -> null
        else -> route
    }
    val primary = tabs.find { it.route == tabRoute }
    val openMap: () -> Unit = { nav.navigate(Route.WORK_SITES) { launchSingleTop = true } }
    val createOrder: (() -> Unit)? = if (role.canCreateOrders) {
        { nav.navigate(Route.NEW_ORDER) { launchSingleTop = true } }
    } else null

    LaunchedEffect(openInbox, nav) {
        if (openInbox) {
            nav.navigate(Route.INBOX) { launchSingleTop = true }
            consumeInbox()
        }
    }

    Scaffold(
        containerColor = Navy,
        topBar = {
            if (primary != null) {
                OperationsHeader(session, { nav.navigate(Route.INBOX) }, { nav.navigate(Route.PROFILE) })
            } else {
                Header(
                    when (route) {
                        Route.NEW_ORDER -> "Pedidos"
                        Route.RESERVATIONS -> "Reservas"
                        Route.NEW_PRODUCT, Route.EDIT_PRODUCT -> "Inventario"
                        Route.STAFF -> "Personal"
                        Route.STAFF_SHIFT -> "Turno"
                        Route.CATALOG_SETTINGS -> "Categorías y ubicaciones"
                        Route.STOCK_HISTORY -> "Movimientos de stock"
                        Route.CUSTOMERS -> "Clientes"
                        Route.REPORTS -> "Reportes"
                        Route.ORDER -> "Detalle del pedido"
                        Route.PRODUCT -> "Ficha del producto"
                        Route.SCANNER -> "Lector de códigos"
                        Route.INBOX -> "Bandeja"
                        Route.PROFILE -> "Cuenta"
                        Route.SETTINGS -> "Preferencias"
                        Route.WORK_SITES, Route.WAREHOUSE_MAP -> "Mapa"
                        Route.ASSISTANT -> stringResource(R.string.assistant_name)
                        Route.PAYMENTS -> "Cobros"
                        Route.INCIDENTS -> "Incidencias de inventario"
                        else -> stringResource(R.string.app_name)
                    },
                    onBack = { nav.popBackStack() },
                )
            }
        },
        bottomBar = { if (primary != null) NavigationTabs(tabs, primary) { nav.main(it.route) } },
    ) { padding ->
        NavHost(
            nav, Route.DASHBOARD, Modifier.padding(padding),
            enterTransition = { fadeIn(tween(220)) + slideInVertically(tween(220)) { it / 26 } },
            exitTransition = { fadeOut(tween(140)) },
        ) {
            composable(Route.DASHBOARD) {
                val state: DashboardViewModel = viewModel {
                    DashboardViewModel(repository) { graph.publishSummary(session, it) }
                }
                val content by state.content.collectAsStateWithLifecycle()
                LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { state.refresh() }
                DashboardScreen(
                    session, content, state::refresh,
                    orders = { status, assigned ->
                        val destination = if (assigned && role == Role.WAREHOUSE) Route.ASSIGNED_ORDERS
                        else status?.let(Route::orders) ?: Route.ORDERS
                        nav.main(destination)
                    },
                    inventory = { alerts -> nav.main(if (alerts) Route.inventoryAlerts() else Route.INVENTORY) },
                    attendance = { nav.main(Route.ATTENDANCE) },
                    assistant = { nav.navigate(Route.ASSISTANT) { launchSingleTop = true } },
                    orderDetail = { nav.navigate(Route.order(it)) },
                    warehouseMap = openMap,
                    scanner = { nav.navigate(Route.SCANNER) },
                    payments = { if (role.canUsePayments) nav.main(Route.PAYMENTS) },
                    incidents = { if (role.canUseIncidents) nav.main(Route.INCIDENTS) },
                    createOrder = createOrder,
                    staff = ({ nav.main(Route.STAFF) }).takeIf { role == Role.ADMIN },
                    reports = ({ nav.navigate(Route.REPORTS) }).takeIf { !session.isDemo && role == Role.ADMIN },
                    customers = ({ nav.navigate(Route.CUSTOMERS) }).takeIf { firebase != null && role == Role.SELLER },
                )
            }
            val reservations = ({ nav.navigate(Route.RESERVATIONS) }).takeIf { firebase != null && role.canUsePayments }
            orderLists(repository, role, createOrder, reservations) { nav.navigate(Route.order(it)) }
            if (firebase != null && reservations != null) composable(Route.RESERVATIONS) {
                val model: FirebaseReservationsViewModel = viewModel { FirebaseReservationsViewModel(firebase.checkout) }
                FirebaseReservationsScreen(model, canSubmit = role == Role.SELLER)
            }
            composable(Route.NEW_ORDER) {
                // Older versions saved this destination in the administrator's back stack.
                if (createOrder == null) {
                    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { nav.popBackStack() }
                    return@composable
                }
                val order: NewOrderViewModel = viewModel { NewOrderViewModel(repository, createSavedStateHandle()) }
                val customers: OrderCustomersViewModel = viewModel { OrderCustomersViewModel(repository) }
                val products: OrderProductsViewModel = viewModel { OrderProductsViewModel(repository) }
                NewOrderScreen(order, customers, products, session.isDemo) { id ->
                    nav.navigate(Route.order(id)) { popUpTo(Route.NEW_ORDER) { inclusive = true } }
                }
            }
            if (role == Role.ADMIN) composable(Route.STAFF) {
                if (session.isDemo) ScreenColumn {
                    StatePanel(
                        "Cuentas de Ventas y Almacén",
                        "Conecta Django e inicia sesión como administrador para crear cuentas, editar sus datos y gestionar el acceso.",
                        R.drawable.ic_person,
                    )
                    OutlinedButton({ nav.navigate(Route.ATTENDANCE) }) { Text("Consultar asistencias de ejemplo") }
                } else if (firebase != null && firebaseProfile != null) {
                    val accounts = checkNotNull(graph.firebaseAccounts)
                    val state: FirebaseStaffViewModel = viewModel { FirebaseStaffViewModel(accounts, firebaseProfile, firebase.attendance) }
                    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { state.refresh() }
                    FirebaseStaffScreen(state, attendance = { nav.navigate(Route.ATTENDANCE) }, shift = { nav.navigate(Route.shift(it)) })
                } else {
                    val state: StaffViewModel = viewModel { StaffViewModel(repository) }
                    StaffScreen(state) { nav.navigate(Route.ATTENDANCE) }
                }
            }
            if (role == Role.ADMIN && !session.isDemo) {
                composable(Route.REPORTS) {
                    val state: ReportsViewModel = viewModel { ReportsViewModel(repository) }
                    ReportsScreen(state)
                }
                if (firebase != null) {
                    composable(Route.CATALOG_SETTINGS) {
                        val model: FirebaseCatalogViewModel = viewModel { FirebaseCatalogViewModel(firebase.catalog) }
                        FirebaseCatalogScreen(model)
                    }
                    composable(Route.STOCK_HISTORY, listOf(navArgument("id") { type = NavType.LongType })) {
                        val id = checkNotNull(it.arguments).getLong("id")
                        val model: FirebaseMovementsViewModel = viewModel { FirebaseMovementsViewModel(firebase.catalog, id) }
                        FirebaseMovementsScreen(model)
                    }
                    composable(Route.STAFF_SHIFT, listOf(navArgument("uid") { type = NavType.StringType })) {
                        val uid = checkNotNull(it.arguments?.getString("uid"))
                        val model: FirebaseShiftViewModel = viewModel { FirebaseShiftViewModel(firebase.attendance, uid) }
                        FirebaseShiftScreen(model)
                    }
                }
                composable(Route.NEW_PRODUCT) {
                    val state: ProductEditorViewModel = viewModel { ProductEditorViewModel(repository, null) }
                    ProductEditorScreen(state) { id ->
                        nav.navigate(Route.product(id)) { popUpTo(Route.NEW_PRODUCT) { inclusive = true } }
                    }
                }
                composable(Route.EDIT_PRODUCT, arguments = listOf(navArgument("id") { type = NavType.LongType })) {
                    val id = checkNotNull(it.arguments).getLong("id")
                    val state: ProductEditorViewModel = viewModel { ProductEditorViewModel(repository, id) }
                    ProductEditorScreen(state) { nav.popBackStack() }
                }
            }
            if (firebase != null && role == Role.SELLER) composable(Route.CUSTOMERS) {
                val model: FirebaseCustomersViewModel = viewModel { FirebaseCustomersViewModel(firebase) }
                FirebaseCustomersScreen(model)
            }
            composable(Route.ORDER, arguments = listOf(navArgument("id") { type = NavType.LongType })) {
                val id = checkNotNull(it.arguments).getLong("id")
                val state: OrderViewModel = viewModel { OrderViewModel(repository, id, role) }
                OrderDetailScreen(state, locateItem = { item ->
                    nav.navigate(Route.warehouseMap(item.storageLocationId, item.locationLabel))
                })
            }
            if (role.canUsePayments) composable(Route.PAYMENTS) {
                val state: PaymentsViewModel = viewModel { PaymentsViewModel(repository) }
                LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { state.resume() }
                PaymentsScreen(state, role) { nav.navigate(Route.order(it)) }
            }
            composable(
                Route.INVENTORY_LIST, arguments = listOf(navArgument("low") { type = NavType.BoolType; defaultValue = false }),
            ) {
                val low = it.arguments?.getBoolean("low") ?: false
                val state: InventoryViewModel = viewModel { InventoryViewModel(repository, low) }
                LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { state.resume() }
                InventoryScreen(
                    state,
                    role,
                    open = { nav.navigate(Route.product(it)) },
                    scanner = { nav.navigate(Route.SCANNER) },
                    warehouseMap = openMap,
                    createProduct = ({ nav.navigate(Route.NEW_PRODUCT) }).takeIf { role == Role.ADMIN && !session.isDemo },
                    catalogSettings = ({ nav.navigate(Route.CATALOG_SETTINGS) }).takeIf { role == Role.ADMIN && firebase != null },
                )
            }
            composable(Route.PRODUCT, arguments = listOf(navArgument("id") { type = NavType.LongType })) {
                val id = checkNotNull(it.arguments).getLong("id")
                val state: ProductViewModel = viewModel { ProductViewModel(repository, id) }
                LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { state.refresh() }
                ProductDetailScreen(
                    state, role,
                    if (role.canUseIncidents) ({ product -> nav.navigate(Route.incidents(product)) }) else null,
                    onWarehouseMap = { location -> nav.navigate(Route.warehouseMap(location)) },
                    editProduct = ({ nav.navigate(Route.editProduct(id)) }).takeIf { role == Role.ADMIN && !session.isDemo },
                    stockHistory = ({ nav.navigate(Route.stockHistory(id)) }).takeIf { role == Role.ADMIN && firebase != null },
                )
            }
            composable(Route.SCANNER) {
                val state: ScannerViewModel = viewModel { ScannerViewModel(repository) }
                ScannerScreen(state, role, { nav.navigate(Route.product(it)) })
            }
            if (role.canUseIncidents) composable(
                Route.INCIDENT_LIST,
                arguments = listOf(navArgument("product") { type = NavType.LongType; defaultValue = 0L }),
            ) {
                val product = it.arguments?.getLong("product")?.takeIf { id -> id > 0L }
                val state: IncidentsViewModel = viewModel { IncidentsViewModel(repository, role) }
                LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { state.resume() }
                IncidentsScreen(state, product)
            }
            composable(Route.ATTENDANCE) {
                val state: AttendanceViewModel = viewModel { AttendanceViewModel(repository, role == Role.ADMIN) }
                LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
                    state.resume()
                    state.loadShift()
                }
                AttendanceScreen(state)
            }
            composable(Route.ASSISTANT) {
                val state: AssistantViewModel = viewModel { AssistantViewModel(repository) }
                AssistantScreen(state, settings.assistantPath, session.isDemo, { nav.navigate(Route.SETTINGS) },
                    firebase = firebase != null, role = role, openResult = { link ->
                        val route = when (link) {
                            is AssistantLink.Shelf -> Route.warehouseMap(link.id, link.location)
                            is AssistantLink.Order -> Route.order(link.id)
                            is AssistantLink.Product -> Route.product(link.id)
                        }
                        nav.navigate(route) { launchSingleTop = true }
                    })
            }
            composable(Route.INBOX) {
                val state: NoticesViewModel = viewModel { NoticesViewModel(repository) }
                NoticesScreen(state, role, { notice ->
                    when {
                        notice.kind.startsWith("incident_") && role.canUseIncidents -> nav.main(Route.INCIDENTS)
                        notice.orderId != null -> nav.navigate(Route.order(notice.orderId))
                        notice.productId != null -> nav.navigate(Route.product(notice.productId))
                        notice.kind.startsWith("attendance_") -> nav.main(Route.ATTENDANCE)
                    }
                })
            }
            composable(Route.PROFILE) {
                val state: ProfileViewModel = viewModel { ProfileViewModel(graph, session) }
                LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { state.refresh() }
                ProfileScreen(
                    session, state,
                    { item -> nav.navigate(if (item.kind == RecentKind.ORDER) Route.order(item.id) else Route.product(item.id)) },
                    onSettings = { nav.navigate(Route.SETTINGS) },
                    onMap = openMap,
                    onLogout = logout,
                )
            }
            locationMaps(graph, repository, session) { id -> nav.navigate(Route.product(id)) }
            composable(Route.SETTINGS) {
                val state: ProfileViewModel = viewModel { ProfileViewModel(graph, session) }
                SettingsScreen(session, settings, state)
            }
        }
    }
}

private fun NavGraphBuilder.locationMaps(
    graph: AppGraph,
    repository: Control360Repository,
    session: Session,
    openProduct: (Long) -> Unit,
) {
    @Composable
    fun MapDestination(locationId: Long? = null, locationLabel: String? = null) {
        LocationsScreen(
            plan = {
                val state: WarehouseMapViewModel = viewModel { WarehouseMapViewModel(repository, locationId, locationLabel) }
                WarehouseMapScreen(state, session.isDemo, openProduct)
            },
            sites = {
                val context = LocalContext.current.applicationContext
                val state: WorkSitesViewModel = viewModel { WorkSitesViewModel(graph, session, WorkSiteGeocoder(context)) }
                WorkSitesScreen(state)
            },
        )
    }

    composable(Route.WORK_SITES) { MapDestination() }
    composable(
        Route.WAREHOUSE_MAP_LOCATION,
        arguments = listOf(
            navArgument("location") { type = NavType.LongType; defaultValue = 0L },
            navArgument("label") { type = NavType.StringType; nullable = true; defaultValue = null },
        ),
    ) {
        MapDestination(
            it.arguments?.getLong("location")?.takeIf { id -> id > 0L },
            it.arguments?.getString("label"),
        )
    }
}

private fun NavGraphBuilder.orderLists(
    repository: Control360Repository, role: Role, create: (() -> Unit)?, reservations: (() -> Unit)?, open: (Long) -> Unit,
) {
    @Composable
    fun OrderList(status: OrderStatus? = null, assigned: Boolean = false) {
        val state: OrdersViewModel = viewModel { OrdersViewModel(repository, status, assigned) }
        LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { state.resume() }
        OrdersScreen(state, role, open, create = create, reservations = reservations)
    }
    composable(
        Route.ORDER_LIST,
        arguments = listOf(navArgument("status") { type = NavType.StringType; nullable = true; defaultValue = null }),
    ) {
        val status = it.arguments?.getString("status")?.let(OrderStatus::fromCode)?.takeUnless { it == OrderStatus.UNKNOWN }
        OrderList(status)
    }
    if (role == Role.WAREHOUSE) composable(Route.ASSIGNED_ORDERS) { OrderList(assigned = true) }
}

private fun NavHostController.main(route: String) {
    navigate(route) {
        popUpTo(Route.DASHBOARD)
        launchSingleTop = true
    }
}

@Composable
private fun Header(title: String, onBack: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().background(Navy).statusBarsPadding().heightIn(min = 54.dp)
            .padding(horizontal = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onBack) { Glyph(R.drawable.ic_back, "Volver", tint = Sky) }
        Text(title, style = MaterialTheme.typography.titleMedium, color = Snow)
    }
}

@Composable
private fun OperationsHeader(session: Session, inbox: () -> Unit, profile: () -> Unit) {
    Column(Modifier.fillMaxWidth().background(Navy).statusBarsPadding()) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 64.dp).padding(start = 20.dp, end = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(9.dp),
        ) {
            Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                VendiaLogo()
            }
            if (session.isDemo) Tag("Demo", Sky, dot = false)
            IconButton(inbox) { Glyph(R.drawable.ic_notifications, "Notificaciones", tint = Mist) }
            IconButton(profile, Modifier.semantics { contentDescription = "Perfil y ajustes" }) {
                Avatar(session.account.name, 34.dp)
            }
        }
        HorizontalDivider(color = Border.copy(alpha = 0.55f))
    }
}

@Composable
private fun NavigationTabs(tabs: List<MainTab>, current: MainTab, go: (MainTab) -> Unit) {
    Column {
        HorizontalDivider(color = Border.copy(alpha = 0.58f))
        NavigationBar(containerColor = Navy) {
            tabs.forEach { destination ->
                NavigationBarItem(
                    selected = destination == current,
                    onClick = { if (destination != current) go(destination) },
                    icon = { Glyph(destination.icon) },
                    label = { Text(destination.label, style = MaterialTheme.typography.labelSmall, maxLines = 1) },
                    colors = NavigationBarItemDefaults.colors(
                        selectedIconColor = Emerald, selectedTextColor = Emerald, indicatorColor = PanelHigh,
                        unselectedIconColor = Mist, unselectedTextColor = Mist,
                    ),
                )
            }
        }
    }
}
