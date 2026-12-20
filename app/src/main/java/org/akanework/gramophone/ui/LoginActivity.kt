package org.akanework.gramophone.ui

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.MotionEvent
import android.view.View
import android.view.inputmethod.EditorInfo
import android.widget.Button
import android.widget.EditText
import android.widget.ImageView
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.dynamicanimation.animation.DynamicAnimation
import androidx.dynamicanimation.animation.SpringAnimation
import androidx.dynamicanimation.animation.SpringForce
import com.google.android.material.textfield.TextInputLayout
import org.akanework.gramophone.R
import org.akanework.gramophone.logic.api.AuthManager
import org.akanework.gramophone.logic.api.GramophoneApi
import org.akanework.gramophone.logic.api.LoginResponse
import org.akanework.gramophone.ui.theme.SalvationMotion
import retrofit2.Call
import retrofit2.Callback
import retrofit2.Response
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory

class LoginActivity : AppCompatActivity() {

    @SuppressLint("ClickableViewAccessibility")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        if (AuthManager.isAuthorized(this)) {
            startMainActivity()
            return
        } else {
            AuthManager.clearToken(this)
        }

        setContentView(R.layout.activity_login)

        val ivLogo = findViewById<ImageView>(R.id.ivLogo)
        val tilUsername = findViewById<TextInputLayout>(R.id.tilUsername)
        val tilPassword = findViewById<TextInputLayout>(R.id.tilPassword)
        val etUsername = findViewById<EditText>(R.id.etUsername)
        val etPassword = findViewById<EditText>(R.id.etPassword)
        val btnLogin = findViewById<Button>(R.id.btnLogin)
        val tvStatus = findViewById<TextView>(R.id.tvStatus)

        // M3 Expressive staggered entrance animations
        val enterInterpolator = SalvationMotion.emphasizedDecelerateInterpolator()
        val entranceViews: List<View> = listOf(ivLogo, tilUsername, tilPassword, btnLogin)
        entranceViews.forEachIndexed { index, v ->
            v.alpha = 0f
            v.translationY = 48f
            if (index == 0) {
                v.scaleX = 0.85f
                v.scaleY = 0.85f
            }
            v.animate()
                .alpha(1f)
                .translationY(0f)
                .scaleX(1f)
                .scaleY(1f)
                .setStartDelay(index * 45L)
                .setDuration(360L)
                .setInterpolator(enterInterpolator)
                .start()
        }

        // Tactile SpringAnimation press feedback on Login button
        val scaleXSpring = SpringAnimation(btnLogin, DynamicAnimation.SCALE_X, 1f).apply {
            spring.dampingRatio = 0.58f
            spring.stiffness = 160f
        }
        val scaleYSpring = SpringAnimation(btnLogin, DynamicAnimation.SCALE_Y, 1f).apply {
            spring.dampingRatio = 0.58f
            spring.stiffness = 160f
        }
        btnLogin.setOnTouchListener { _, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    scaleXSpring.animateToFinalPosition(0.94f)
                    scaleYSpring.animateToFinalPosition(0.94f)
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    scaleXSpring.animateToFinalPosition(1f)
                    scaleYSpring.animateToFinalPosition(1f)
                }
            }
            false
        }

        fun shakeOnError(target: View) {
            SpringAnimation(target, DynamicAnimation.TRANSLATION_X, 0f).apply {
                spring.dampingRatio = SpringForce.DAMPING_RATIO_HIGH_BOUNCY
                spring.stiffness = SpringForce.STIFFNESS_HIGH
                setStartVelocity(900f)
                start()
            }
        }

        val retrofit = Retrofit.Builder()
            .baseUrl("http://185.196.41.31/")
            .addConverterFactory(GsonConverterFactory.create())
            .build()

        val api = retrofit.create(GramophoneApi::class.java)

        fun performLogin() {
            val user = etUsername.text.toString()
            val pass = etPassword.text.toString()

            if (user.isEmpty() || pass.isEmpty()) {
                shakeOnError(if (user.isEmpty()) tilUsername else tilPassword)
                return
            }

            btnLogin.isEnabled = false
            tvStatus.alpha = 0f
            tvStatus.text = "Signing in..."
            tvStatus.animate().alpha(1f).setDuration(180L).start()

            api.login(user, pass).enqueue(object : Callback<LoginResponse> {
                override fun onResponse(call: Call<LoginResponse>, response: Response<LoginResponse>) {
                    btnLogin.isEnabled = true
                    if (response.isSuccessful && response.body() != null) {
                        val token = response.body()!!.access_token
                        AuthManager.saveToken(this@LoginActivity, token)

                        val prefs = getSharedPreferences("auth_prefs", Context.MODE_PRIVATE)
                        prefs.edit().putString("username", user).apply()

                        startMainActivity()
                    } else {
                        tvStatus.text = "Error: ${response.code()} ${response.message()}"
                        shakeOnError(tilPassword)
                    }
                }

                override fun onFailure(call: Call<LoginResponse>, t: Throwable) {
                    btnLogin.isEnabled = true
                    tvStatus.text = "Connection failed: ${t.message}"
                    shakeOnError(tvStatus)
                }
            })
        }

        btnLogin.setOnClickListener { performLogin() }
        etPassword.imeOptions = EditorInfo.IME_ACTION_DONE
        etPassword.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_DONE) {
                performLogin()
                true
            } else false
        }
    }

    private fun startMainActivity() {
        val intent = Intent(this, MainActivity::class.java)
        startActivity(intent)
        finish()
    }
}
