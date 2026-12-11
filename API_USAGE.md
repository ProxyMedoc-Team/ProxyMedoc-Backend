# API Usage — proxymedoc-backend

Ce projet a été généré comme consommateur du Kernel Yowyob.

## Configuration requise

| Variable | Rôle |
| --- | --- |
| KERNEL_BASE_URL / NEXT_PUBLIC_API_URL / EXPO_PUBLIC_API_URL | URL publique du Kernel ou du backend proxy. |
| KERNEL_CLIENT_ID / NEXT_PUBLIC_KERNEL_CLIENT_ID / EXPO_PUBLIC_KERNEL_CLIENT_ID | Identifiant ClientApplication. |
| KERNEL_API_KEY | Secret serveur uniquement. Ne jamais exposer côté navigateur ou mobile. |
| KERNEL_TENANT_ID / NEXT_PUBLIC_KERNEL_TENANT_ID / EXPO_PUBLIC_KERNEL_TENANT_ID | Tenant cible. |


## Cores du noyau consommés

| Service | Module | Préfixe du client | Droit demandé | Endpoints |
| --- | --- | --- | --- | --- |
| organization | RT-comops-organization-core | `/api/organizations` | `ORGANIZATION` | 93 |
| auth | RT-comops-auth-core | `/api/auth` | socle (aucun droit) | 51 |
| roles | RT-comops-roles-core | `/api/roles` | socle (aucun droit) | 10 |
| file | RT-comops-file-core | `/api/files` | socle (aucun droit) | 19 |
| platform | RT-comops-kernel-core | `/api` | socle (aucun droit) | 41 |
| notification | RT-comops-notification-core | `/api/notifications` | `NOTIFICATION` | 14 |
| addresses | RT-comops-common-core | `/api` | socle (aucun droit) | 6 |
| administration | RT-comops-administration-core | `/api/administration` | socle (aucun droit) | 46 |
| actor | RT-comops-actor-core | `/api/actors` | socle (aucun droit) | 13 |

Un droit « socle » n'est pas demandé : tout backend authentifié appelle ces endpoints.
Les clients générés acceptent un chemin relatif au préfixe (`/items`) ou un chemin complet
copié depuis la liste ci-dessous (`/api/...`).

## Endpoints par core

Extraits des contrôleurs du noyau (commit `51a08ae140ae`).

### Organization (organization)
- `GET /api/agencies/{agencyId}/addresses`
- `POST /api/agencies/{agencyId}/addresses`
- `DELETE /api/agencies/{agencyId}/addresses/{addressId}`
- `GET /api/agencies/{agencyId}/affiliations`
- `POST /api/agencies/{agencyId}/affiliations`
- `GET /api/agencies/{agencyId}/contacts`
- `POST /api/agencies/{agencyId}/contacts`
- `DELETE /api/agencies/{agencyId}/contacts/{contactId}`
- `GET /api/agencies/{agencyId}/domains`
- `POST /api/agencies/{agencyId}/domains`
- `GET /api/agencies/{agencyId}/schedule`
- `POST /api/agencies/{agencyId}/schedule/exceptions`
- `DELETE /api/agencies/{agencyId}/schedule/exceptions/{exceptionId}`
- `PUT /api/agencies/{agencyId}/schedule/regular`
- `GET /api/agencies/{agencyId}/schedule/status`
- `GET /api/business-domains`
- `POST /api/business-domains`
- `GET /api/employees`
- `DELETE /api/employees/{membershipId}`
- `PUT /api/employees/{membershipId}`
- `POST /api/employees/{membershipId}/resend-invitation`
- `POST /api/employees/invitations/accept`
- `POST /api/employees/invite`
- `GET /api/employees/roles`
- `GET /api/organizations`
- `POST /api/organizations`
- `GET /api/organizations/{organizationId}`
- `PATCH /api/organizations/{organizationId}`
- `GET /api/organizations/{organizationId}/activities`
- `POST /api/organizations/{organizationId}/activities`
- `GET /api/organizations/{organizationId}/actors`
- `POST /api/organizations/{organizationId}/actors`
- `GET /api/organizations/{organizationId}/addresses`
- `POST /api/organizations/{organizationId}/addresses`
- `DELETE /api/organizations/{organizationId}/addresses/{addressId}`
- `GET /api/organizations/{organizationId}/agencies`
- `POST /api/organizations/{organizationId}/agencies`
- `PATCH /api/organizations/{organizationId}/agencies/{agencyId}`
- `POST /api/organizations/{organizationId}/agencies/{agencyId}/activate`
- `POST /api/organizations/{organizationId}/agencies/{agencyId}/close`
- `GET /api/organizations/{organizationId}/agencies/{agencyId}/operational-responsibilities`
- `POST /api/organizations/{organizationId}/agencies/{agencyId}/operational-responsibilities`
- `GET /api/organizations/{organizationId}/agencies/{agencyId}/operational-site-profile`
- `PUT /api/organizations/{organizationId}/agencies/{agencyId}/operational-site-profile`
- `GET /api/organizations/{organizationId}/agencies/{agencyId}/operational-site-readiness`
- `GET /api/organizations/{organizationId}/agencies/{agencyId}/physical-spaces`
- `POST /api/organizations/{organizationId}/agencies/{agencyId}/physical-spaces`
- `GET /api/organizations/{organizationId}/agencies/{agencyId}/physical-spaces/tree`
- `POST /api/organizations/{organizationId}/agencies/{agencyId}/suspend`
- `POST /api/organizations/{organizationId}/approve`
- `GET /api/organizations/{organizationId}/certifications`
- `POST /api/organizations/{organizationId}/certifications`
- `POST /api/organizations/{organizationId}/close`
- `POST /api/organizations/{organizationId}/commercial-subscriptions`
- `GET /api/organizations/{organizationId}/contacts`
- `POST /api/organizations/{organizationId}/contacts`
- `DELETE /api/organizations/{organizationId}/contacts/{contactId}`
- `GET /api/organizations/{organizationId}/delegation/change-requests`
- `POST /api/organizations/{organizationId}/delegation/change-requests`
- `POST /api/organizations/{organizationId}/delegation/change-requests/{requestId}/decision`
- `DELETE /api/organizations/{organizationId}/delegation/manager`
- `POST /api/organizations/{organizationId}/delegation/manager`
- `GET /api/organizations/{organizationId}/domains`
- `POST /api/organizations/{organizationId}/domains`
- `POST /api/organizations/{organizationId}/reject`
- `POST /api/organizations/{organizationId}/reopen`
- `GET /api/organizations/{organizationId}/services`
- `POST /api/organizations/{organizationId}/services`
- `DELETE /api/organizations/{organizationId}/services/{serviceCode}`
- `PATCH /api/organizations/{organizationId}/services/{serviceCode}/quota`
- `POST /api/organizations/{organizationId}/suspend`
- `POST /api/organizations/{organizationId}/transfer/{newOwnerId}`
- `GET /api/organizations/commercial-subscriptions/catalog`
- `POST /api/organizations/commercial-subscriptions/plans`
- `DELETE /api/organizations/commercial-subscriptions/plans/{planCode}`
- `PATCH /api/organizations/commercial-subscriptions/plans/{planCode}`
- `GET /api/organizations/my`
- `POST /api/organizations/opening-hours`
- `GET /api/organizations/opening-hours/{organizationId}/agencies/{agencyId}`
- `POST /api/organizations/points-of-interest`
- `GET /api/organizations/points-of-interest/{organizationId}/agencies/{agencyId}`
- `GET /api/organizations/search`
- `GET /api/organizations/services/catalog`
- `GET /api/organizations/services/packs`
- `GET /api/pois`
- `POST /api/pois`
- `DELETE /api/pois/link`
- `POST /api/pois/link`
- `GET /api/public/organizations/{organizationId}/branding`
- `GET /api/warehouses`
- `POST /api/warehouses`
- `DELETE /api/warehouses/{warehouseId}`
- `PATCH /api/warehouses/{warehouseId}`

### Auth (auth)
- `GET /.well-known/oauth-authorization-server`
- `GET /.well-known/openid-configuration`
- `POST /api/auth/captcha`
- `POST /api/auth/captcha/verify`
- `POST /api/auth/change-password`
- `POST /api/auth/discover-contexts`
- `POST /api/auth/discover-sign-up-contexts`
- `POST /api/auth/email-verification/confirm`
- `POST /api/auth/email-verification/request`
- `POST /api/auth/email-verification/resend`
- `POST /api/auth/forgot-password`
- `POST /api/auth/identify`
- `POST /api/auth/identity-migration/challenge`
- `POST /api/auth/identity-migration/confirm`
- `POST /api/auth/login`
- `POST /api/auth/login/mfa/confirm`
- `POST /api/auth/logout`
- `GET /api/auth/me/memberships`
- `POST /api/auth/me/spaces`
- `DELETE /api/auth/me/spaces/{tenantId}`
- `POST /api/auth/me/spaces/{tenantId}/deletion-challenge`
- `GET /api/auth/me/workspaces`
- `POST /api/auth/mfa/confirm`
- `POST /api/auth/mfa/disable`
- `POST /api/auth/mfa/disable/challenge`
- `POST /api/auth/mfa/enable`
- `POST /api/auth/otp`
- `POST /api/auth/otp/verify`
- `POST /api/auth/password-reset/issue`
- `POST /api/auth/phone-verification/confirm`
- `POST /api/auth/phone-verification/request`
- `POST /api/auth/refresh`
- `POST /api/auth/register`
- `POST /api/auth/reset-password`
- `POST /api/auth/select-context`
- `POST /api/auth/sign-up`
- `POST /api/auth/users/{userId}/mfa-exemption`
- `POST /api/auth/users/{userId}/reset-password`
- `GET /api/users/me`
- `GET /api/users/me/applications`
- `PUT /api/users/me/avatar`
- `PUT /api/users/me/identity-onboarding`
- `PUT /api/users/me/onboarding`
- `PUT /api/users/me/plan`
- `GET /auth/reset-password`
- `POST /auth/reset-password`
- `GET /auth/verify-email`
- `POST /oauth2/introspect`
- `POST /oauth2/token`
- `GET /oauth2/userinfo`
- `POST /oauth2/userinfo`

### Roles (roles)
- `POST /api/permissions/solution`
- `GET /api/roles`
- `POST /api/roles`
- `DELETE /api/roles/{id}`
- `GET /api/roles/{id}`
- `GET /api/roles/assignments`
- `POST /api/roles/assignments`
- `DELETE /api/roles/assignments/{id}`
- `POST /api/roles/solution`
- `POST /api/roles/solution/assignments`

### File (file)
- `POST /api/document-governance/documents/{documentLinkId}/reviews`
- `PUT /api/document-governance/organizations/{organizationId}/agencies/{agencyId}/policies/{targetType}/{documentCategory}`
- `GET /api/document-governance/organizations/{organizationId}/checklist/{targetType}/{targetId}`
- `GET /api/document-governance/organizations/{organizationId}/overview`
- `PUT /api/document-governance/organizations/{organizationId}/policies/{targetType}/{documentCategory}`
- `GET /api/document-governance/targets/{targetType}/{targetId}`
- `GET /api/document-hub/accounts/{userId}`
- `POST /api/document-hub/links`
- `GET /api/document-hub/organizations/{organizationId}`
- `GET /api/document-hub/organizations/{organizationId}/overview`
- `GET /api/document-hub/targets/{targetType}/{targetId}`
- `POST /api/files`
- `GET /api/files/{fileId}`
- `GET /api/files/{fileId}/content`
- `GET /api/files/{fileId}/metadata`
- `POST /api/files/{fileId}/reanalyze`
- `GET /api/files/{fileId}/review`
- `GET /api/files/{fileId}/signed-url`
- `GET /api/public/files/{tenantId}/{fileId}`

### Plateforme (Kernel) (platform)
- `GET /.well-known/jwks.json`
- `GET /api/client-applications`
- `POST /api/client-applications`
- `PATCH /api/client-applications/{clientApplicationId}`
- `POST /api/client-applications/{clientApplicationId}/activate`
- `POST /api/client-applications/{clientApplicationId}/approve`
- `POST /api/client-applications/{clientApplicationId}/owner`
- `POST /api/client-applications/{clientApplicationId}/ownership-claim`
- `POST /api/client-applications/{clientApplicationId}/reject`
- `POST /api/client-applications/{clientApplicationId}/revoke`
- `POST /api/client-applications/{clientApplicationId}/rotate-secret`
- `GET /api/client-applications/me`
- `POST /api/client-applications/me/authorize`
- `GET /api/client-applications/mine`
- `POST /api/client-applications/mine`
- `POST /api/client-applications/mine/{clientApplicationId}/revoke`
- `POST /api/client-applications/mine/{clientApplicationId}/rotate-secret`
- `PATCH /api/client-applications/mine/{clientApplicationId}/services`
- `POST /api/client-applications/ownership-claim`
- `GET /api/client-applications/ownership-claims`
- `POST /api/client-applications/ownership-claims/{claimId}/approve`
- `POST /api/client-applications/ownership-claims/{claimId}/reject`
- `GET /api/client-applications/pending-review`
- `GET /api/client-applications/plans`
- `POST /api/client-applications/plans`
- `DELETE /api/client-applications/plans/{planCode}`
- `PATCH /api/client-applications/plans/{planCode}`
- `GET /api/gateway/forward-auth`
- `GET /api/observability/aggregates/version`
- `GET /api/observability/outbox/events`
- `GET /api/observability/outbox/summary`
- `GET /api/observability/projections`
- `GET /api/observability/projections/summary`
- `GET /api/observability/runtime`
- `GET /api/platform-services`
- `POST /api/platform-services`
- `DELETE /api/platform-services/{code}`
- `GET /api/system-audits/integrity-check`
- `GET /api/system-audits/me`
- `GET /api/system-audits/organization`
- `GET /api/system-audits/organization/search`

### Notification (notification)
- `GET /api/notifications/deliveries`
- `POST /api/notifications/deliveries`
- `GET /api/notifications/inbox`
- `POST /api/notifications/inbox/{deliveryId}/read`
- `POST /api/notifications/preferences`
- `GET /api/notifications/preferences/me`
- `GET /api/notifications/preferences/users/{userId}`
- `GET /api/notifications/providers`
- `POST /api/notifications/providers`
- `GET /api/notifications/reminders`
- `POST /api/notifications/reminders`
- `GET /api/notifications/templates`
- `POST /api/notifications/templates`
- `POST /api/realtime/tickets`

### Adresses & contacts (addresses)
- `GET /api/addresses`
- `POST /api/addresses`
- `DELETE /api/addresses/{addressId}`
- `GET /api/contacts`
- `POST /api/contacts`
- `DELETE /api/contacts/{contactId}`

### Administration (administration)
- `GET /api/administration/audit`
- `GET /api/administration/governance/agencies`
- `POST /api/administration/governance/agencies/{agencyId}`
- `GET /api/administration/governance/business-actors`
- `POST /api/administration/governance/business-actors/{businessActorId}`
- `POST /api/administration/governance/business-actors/{primaryBusinessActorId}/merge/{duplicateBusinessActorId}`
- `GET /api/administration/governance/business-actors/all`
- `POST /api/administration/governance/identity-onboarding/{userId}`
- `GET /api/administration/governance/organizations`
- `POST /api/administration/governance/organizations/{organizationId}`
- `POST /api/administration/governance/organizations/{organizationId}/all`
- `GET /api/administration/governance/organizations/all`
- `POST /api/administration/operational-excellence/documents/{documentLinkId}/approve`
- `POST /api/administration/operational-excellence/organizations/{organizationId}/agencies/{agencyId}/commission-site`
- `GET /api/administration/operational-excellence/organizations/{organizationId}/agencies/{agencyId}/pilotage`
- `GET /api/administration/operational-excellence/organizations/{organizationId}/compliance`
- `POST /api/administration/operational-excellence/organizations/{organizationId}/inventory-campaigns/prepare`
- `GET /api/administration/operational-excellence/organizations/{organizationId}/pilotage`
- `GET /api/administration/operational-excellence/organizations/{organizationId}/timeline`
- `POST /api/administration/operational-excellence/resources/{resourceId}/commission`
- `POST /api/administration/operational-excellence/resources/{resourceId}/retire`
- `GET /api/administration/permissions`
- `GET /api/administration/profile-reviews`
- `POST /api/administration/profile-reviews/{reviewId}/reject`
- `POST /api/administration/profile-reviews/{reviewId}/validate`
- `GET /api/administration/profile-reviews/page`
- `GET /api/administration/profile-reviews/subjects/{subjectType}/{subjectId}`
- `GET /api/administration/role-templates`
- `GET /api/administration/roles`
- `POST /api/administration/roles`
- `DELETE /api/administration/roles/{roleId}`
- `GET /api/administration/roles/{roleId}`
- `PATCH /api/administration/roles/{roleId}`
- `POST /api/administration/roles/{roleId}/clone`
- `PUT /api/administration/roles/{roleId}/permissions`
- `POST /api/administration/roles/defaults`
- `GET /api/administration/settings/general-options`
- `PUT /api/administration/settings/general-options`
- `GET /api/administration/settings/platform-options`
- `PUT /api/administration/settings/platform-options`
- `GET /api/administration/users`
- `GET /api/administration/users/{userId}/roles`
- `POST /api/administration/users/{userId}/roles`
- `DELETE /api/administration/users/{userId}/roles/{assignmentId}`
- `GET /api/profile-review/business-actor/me`
- `GET /api/profile-review/organizations/{organizationId}`

### Actor (actor)
- `POST /api/actors`
- `PUT /api/actors/{actorId}`
- `GET /api/actors/{actorId}/addresses`
- `POST /api/actors/{actorId}/addresses`
- `DELETE /api/actors/{actorId}/addresses/{addressId}`
- `GET /api/actors/{actorId}/contacts`
- `POST /api/actors/{actorId}/contacts`
- `DELETE /api/actors/{actorId}/contacts/{contactId}`
- `GET /api/actors/me`
- `PUT /api/actors/me`
- `PUT /api/actors/me/identity`
- `POST /api/actors/me/reactivate`
- `POST /api/actors/onboarding`

## Fichiers générés

- `src/main/java/com/yowyob/proxymedoc/adapter/out/kernel/KernelWebClientConfiguration.java`
- `src/main/java/com/yowyob/proxymedoc/adapter/out/kernel/OrganizationKernelClient.java`
- `src/main/java/com/yowyob/proxymedoc/adapter/out/kernel/AuthKernelClient.java`
- `src/main/java/com/yowyob/proxymedoc/adapter/out/kernel/RolesKernelClient.java`
- `src/main/java/com/yowyob/proxymedoc/adapter/out/kernel/FileKernelClient.java`
- `src/main/java/com/yowyob/proxymedoc/adapter/out/kernel/PlatformKernelClient.java`
- `src/main/java/com/yowyob/proxymedoc/adapter/out/kernel/NotificationKernelClient.java`
- `src/main/java/com/yowyob/proxymedoc/adapter/out/kernel/AddressesKernelClient.java`
- `src/main/java/com/yowyob/proxymedoc/adapter/out/kernel/AdministrationKernelClient.java`
- `src/main/java/com/yowyob/proxymedoc/adapter/out/kernel/ActorKernelClient.java`

## Règle importante

Les endpoints ci-dessus sont ceux du noyau au moment de la génération. Si un module change, relancer
`yowyob sync` côté initializr plutôt que de corriger cette liste à la main.
