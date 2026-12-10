package purchase.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import purchase.domain.rule.*;

import java.util.List;

@Configuration
public class RuleConfig {

    @Bean
    PurchasePolicy purchasePolicy() {
        return new PurchasePolicy();
    }

    @Bean
    DraftRule draftValidationRule() {
        return new DraftRule();
    }

    @Bean
    ApprovalRule approvalRule() {
        return new ApprovalRule();
    }

    @Bean
    OrderRule orderRule() {
        return new OrderRule();
    }

    @Bean
    CompletionRule completionRule() {
        return new CompletionRule();
    }

    @Bean
    PurchaseRule purchaseRule(PurchasePolicy policy,
                              DraftRule draft,
                              ApprovalRule approval,
                              OrderRule order,
                              CompletionRule completion) {
        List<PurchaseRule> rules = List.of(policy, draft, approval, order, completion);
        return (purchase, target) -> rules.forEach(rule -> rule.check(purchase, target));
    }
}
