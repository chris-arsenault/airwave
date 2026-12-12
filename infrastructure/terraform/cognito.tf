module "ctx" {
  source = "git::https://github.com/chris-arsenault/ahara-tf-patterns.git//modules/platform-context"
}

module "cognito_app" {
  source  = "git::https://github.com/chris-arsenault/ahara-tf-patterns.git//modules/cognito-app"
  name    = "${local.prefix}-app"
  cognito = module.ctx.cognito

  # Managed login: the site sends people to the pool's pages and back.
  public_oauth_client = true
  callback_urls       = ["https://${local.frontend_hostname}/"]
  logout_urls         = ["https://${local.frontend_hostname}/"]
  # The Android widget signs in with a password against this client.
  keep_password_auth = true
}
