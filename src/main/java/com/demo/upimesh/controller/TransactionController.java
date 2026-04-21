package com.demo.upimesh.controller;

import com.demo.upimesh.model.Transaction;
import com.demo.upimesh.repository.TransactionRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * Exposes transaction history for the demo dashboard.
 *
 * GET /api/transactions          — latest 20 across all users
 * GET /api/transactions?vpa=x   — all transactions for a specific VPA (as sender OR receiver)
 */
@RestController
@RequestMapping("/api")
public class TransactionController {

    @Autowired
    private TransactionRepository txRepo;

    @GetMapping("/transactions")
    public List<Transaction> listTransactions(@RequestParam(required = false) String vpa) {
        if (vpa != null && !vpa.isBlank()) {
            return txRepo.findBySenderVpaOrReceiverVpaOrderByIdDesc(vpa, vpa);
        }
        return txRepo.findTop20ByOrderByIdDesc();
    }
}
