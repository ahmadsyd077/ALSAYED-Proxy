# ALSAYED Proxy — Account terms and privacy notice

Working draft for the planned account service. Not published. The field list below is a proposal for review before implementation.

## Registration screen

Show the email and password fields, a password recovery link and a link to create an account. On registration, show the disclosure immediately above an unchecked acceptance box. Link both documents and provide the disclosure and terms in a language the user understands. Returning users who accepted the current version sign in without repeated prompts. Existing accounts without acceptance must see the disclosure before sync starts.

**English disclosure**

When you save a new proxy profile, the app automatically sends your account ID, a generated profile ID and the time it was added to authorised service administrators for profile management. These records link your account to each addition. Proxy addresses, profile names, usernames, passwords, tokens and profile links stay out of this sync.

☐ I agree to the Terms of Use and Privacy Notice, including the automatic sharing described above.

**النص العربي بجوار خانة الموافقة**

عند حفظ بروفايل بروكسي جديد، يرسل التطبيق تلقائيًا إلى مسؤولي الخدمة المخوّلين معرّف حسابك ومعرّفًا يولّده التطبيق للبروفايل ووقت إضافته، لإدارة سجلات البروفايلات. يتيح ذلك للإدارة ربط كل إضافة بحسابك. لا تشمل المزامنة عنوان الخادم أو اسم البروفايل أو اسم المستخدم أو كلمة المرور أو رموز المصادقة أو روابط البروفايلات.

☐ أوافق على شروط الاستخدام وسياسة الخصوصية، بما في ذلك المشاركة التلقائية الموضّحة أعلاه.

## Terms of Use

### 1. Accounts

Use an email address you control. Keep your credentials private. If you suspect unauthorised access, reset your password and contact support.

### 2. Acceptable use

Use only networks, proxies and devices you have permission to use. Do not intercept another person’s traffic, misuse their credentials or interfere with their devices.

### 3. Privacy

Review the Privacy Notice before registration. Do not put credentials in profile labels or support messages. The registration screen describes the automatic administrator sync in section 8.

### 4. Device permissions

Review each permission before granting access. Root mode can change device routing and firewall rules. VPN mode requests Android VPN access. You can decline a permission, which may prevent the related feature from working.

### 5. Proxies and free servers

Review the provider before connecting. Providers may observe connection metadata. Speed, availability and exit location can vary. A proxy cannot guarantee anonymity.

### 6. Linked devices

Only link devices you own or are authorised to manage. Account registration alone does not grant remote control. Each device requires separate authorisation and a way to revoke it.

### 7. Service limits and responsibilities

Network changes, server outages and device restrictions may interrupt connectivity. Review the selected routing and failure behaviour before relying on a connection. Report unexpected behaviour to support.

### 8. Automatic administrator sync

After acceptance, each newly saved profile creates an administrative record containing the account ID, a generated profile ID and creation time. Authorised administrators use it to track profile additions. The record cannot be used to connect to the proxy. There is no separate prompt for each addition. Previously saved profiles are not uploaded retroactively.

## Privacy Notice

The account service uses your email for sign-in and recovery. It records the accepted document version and acceptance time. The administrator sync is limited to the three fields in section 8. Profile names, server endpoints, proxy credentials, authentication tokens, configuration files and import links are excluded. Account passwords are never included in profile records.

## Before publication — internal checklist

- Confirm the exact fields and purpose. Keep all language versions and the actual transmitted fields consistent. Provide full translations before release.
- Identify the operator, support contact, processors, retention periods and procedures for access, deletion, withdrawal and account closure. Review jurisdiction-specific requirements before publication.
- Test declined acceptance, existing accounts and returning sign-in. Confirm no records are sent before acceptance. Verify administrator permissions, duplicate handling, payloads and logs with synthetic profiles.
