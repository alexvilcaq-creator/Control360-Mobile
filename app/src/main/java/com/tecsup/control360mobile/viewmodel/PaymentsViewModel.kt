package com.tecsup.control360mobile.viewmodel

import com.tecsup.control360mobile.domain.Control360Repository
import com.tecsup.control360mobile.domain.Payment
import com.tecsup.control360mobile.domain.Read

internal class PaymentsViewModel(repository: Control360Repository) : PagedViewModel<String, Payment>("", { search, page ->
    Read(repository.payments(search, page))
})
